package balbucio.dynadot4j.stub;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.jetbrains.annotations.Nullable;
import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Stub HTTP em memória da API REST v2 da Dynadot, para testes e desenvolvimento local.
 *
 * <p><strong>Somente teste.</strong> Aceita qualquer credencial, não cobra nada e não fala com
 * a Dynadot. O estado (domínios registrados, pedidos e contatos) vive em memória e some quando
 * o processo fecha.</p>
 *
 * <p>Uso standalone:</p>
 * <pre>{@code
 * java -jar dynadot4j-stub.jar --port 9006
 * }</pre>
 *
 * <p>Uso embutido em testes:</p>
 * <pre>{@code
 * try (DynadotStubServer server = DynadotStubServer.start()) {
 *     DynadotConfig config = DynadotConfig.builder()
 *             .apiKey("stub").apiSecret("stub")
 *             .priceLevel(AccountPriceLevel.REGULAR)
 *             .endpointUrl(server.baseUrl())
 *             .executorService(executor)
 *             .build();
 *     // ...
 * }
 * }</pre>
 */
public final class DynadotStubServer implements AutoCloseable {

    public static final int DEFAULT_PORT = 9006;
    public static final String DEFAULT_HOST = "127.0.0.1";

    private static final Set<String> DEFAULT_TAKEN = Set.of(
            "example.com", "example.net", "google.com", "taken.com", "openai.com");

    private static final Map<String, Double> TLD_PRICES = Map.ofEntries(
            Map.entry("com", 12.99),
            Map.entry("net", 14.99),
            Map.entry("org", 13.99),
            Map.entry("xyz", 2.99),
            Map.entry("app", 14.99),
            Map.entry("dev", 12.99),
            Map.entry("shop", 3.99),
            Map.entry("store", 4.99),
            Map.entry("site", 2.99),
            Map.entry("online", 1.99),
            Map.entry("bio", 9.99),
            Map.entry("vip", 4.99),
            Map.entry("host", 9.99),
            Map.entry("co", 29.99));

    private static final Set<String> PREMIUM = Set.of("premium.com", "premium.net");
    private static final Set<String> TERMINAL_TRANSFER = Set.of("Transferred", "Failed", "Cancelled");

    private final HttpServer http;
    private final ExecutorService executor;
    private final Config config;
    private final State state = new State();
    private final CountDownLatch stopped = new CountDownLatch(1);
    private final String baseUrl;
    private final List<RecordedRequest> recorded = new CopyOnWriteArrayList<>();
    private final ConcurrentLinkedQueue<Scripted> scripted = new ConcurrentLinkedQueue<>();

    private DynadotStubServer(HttpServer http, ExecutorService executor, Config config) {
        this.http = http;
        this.executor = executor;
        this.config = config;
        String host = config.host();
        String displayHost = host.contains(":") ? "[" + host + "]" : host;
        this.baseUrl = "http://" + displayHost + ":" + http.getAddress().getPort();
    }

    public static DynadotStubServer start() throws IOException {
        return start(Config.defaults());
    }

    public static DynadotStubServer start(Config config) throws IOException {
        InetAddress address = InetAddress.getByName(config.host());
        if (!address.isLoopbackAddress() && !config.allowRemote()) {
            throw new IllegalStateException(
                    "o stub aceita qualquer credencial e só deve escutar em loopback; "
                            + "use --allow-remote para assumir o risco explicitamente");
        }
        HttpServer http = HttpServer.create(new InetSocketAddress(address, config.port()), 0);
        ExecutorService executor = Executors.newCachedThreadPool();
        DynadotStubServer server = new DynadotStubServer(http, executor, config);
        http.createContext("/", server::handle);
        http.setExecutor(executor);
        http.start();
        if (!config.quiet()) {
            server.printBanner();
        }
        return server;
    }

    public String baseUrl() {
        return baseUrl;
    }

    public int port() {
        return http.getAddress().getPort();
    }

    // ------------------------------------------------------------------ //
    // Controle de teste: falhas scriptadas e gravação de requisições
    // ------------------------------------------------------------------ //

    /**
     * Resposta scriptada para a próxima chamada que casar {@code method} + {@code path}
     * (path sem query string, com ou sem barra inicial). Permite exercitar recusa
     * (4xx), limite de requisições (429), erro de servidor (5xx), atraso e corpo
     * inválido sem depender da Dynadot.
     */
    public DynadotStubServer next(String method, String path, Reply reply) {
        scripted.add(new Scripted(method.toUpperCase(Locale.ROOT), normalizePath(path), reply));
        return this;
    }

    /** Todas as requisições recebidas, na ordem de chegada. */
    public List<RecordedRequest> requests() {
        return List.copyOf(recorded);
    }

    public List<RecordedRequest> requests(String method, String path) {
        String normalizedMethod = method.toUpperCase(Locale.ROOT);
        String normalizedPath = normalizePath(path);
        return recorded.stream()
                .filter(request -> request.method().equals(normalizedMethod) && request.path().equals(normalizedPath))
                .toList();
    }

    /** Última requisição recebida para método + path, ou {@code null}. */
    public RecordedRequest lastRequest(String method, String path) {
        List<RecordedRequest> matching = requests(method, path);
        return matching.isEmpty() ? null : matching.get(matching.size() - 1);
    }

    public void clearRequests() {
        recorded.clear();
    }

    /** Quando ligado, {@code register} responde a recusa de análise manual (código 500) e cria o pedido. */
    public void setRegisterInvestigation(boolean enabled) {
        state.registerInvestigation = enabled;
    }

    /** Quando ligado, {@code transfer_in} responde {@code 202 Accepted} em vez de {@code 200 Success}. */
    public void setTransferResponds202(boolean enabled) {
        state.transferResponds202 = enabled;
    }

    public int latestOrderId() {
        return state.orderSeq.get();
    }

    public boolean isRegistered(String domain) {
        return state.registered.contains(domain.toLowerCase(Locale.ROOT));
    }

    /** Marca o pedido como concluído; pedidos de registro passam a ter o domínio na conta. */
    public void completeOrder(int orderId) {
        state.completeOrder(orderId, "Completed");
    }

    public void setOrderStatus(int orderId, String status) {
        state.completeOrder(orderId, status);
    }

    public void setTransferStatus(String domain, String status) {
        state.setTransferStatus(domain, status, null);
    }

    /** Conclui a transferência mais recente do domínio: ele passa a pertencer à conta. */
    public void completeTransfer(String domain) {
        state.setTransferStatus(domain, "Transferred", null);
    }

    public void failTransfer(String domain, String reason) {
        state.setTransferStatus(domain, "Failed", reason);
    }

    public void await() {
        try {
            stopped.await();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    @Override
    public void close() {
        http.stop(0);
        executor.shutdownNow();
        stopped.countDown();
    }

    public static void main(String[] args) {
        if (contains(args, "--help") || contains(args, "-h")) {
            printUsage();
            return;
        }
        Config config;
        try {
            config = parseArgs(args);
        } catch (IllegalArgumentException exception) {
            System.err.println("dynadot4j-stub: " + exception.getMessage());
            System.err.println();
            printUsage();
            System.exit(2);
            return;
        }
        try {
            DynadotStubServer server = start(config);
            Runtime.getRuntime().addShutdownHook(new Thread(server::close, "dynadot4j-stub-shutdown"));
            server.await();
        } catch (IOException exception) {
            System.err.println("dynadot4j-stub: falha ao iniciar: " + exception.getMessage());
            System.exit(1);
        } catch (IllegalStateException exception) {
            System.err.println("dynadot4j-stub: " + exception.getMessage());
            System.exit(2);
        }
    }

    // ------------------------------------------------------------------ //
    // Roteamento
    // ------------------------------------------------------------------ //

    private void handle(HttpExchange exchange) throws IOException {
        try {
            String path = exchange.getRequestURI().getPath();
            if (path.startsWith("/")) path = path.substring(1);
            String[] parts = path.split("/");
            String method = exchange.getRequestMethod();
            Map<String, String> query = query(exchange.getRequestURI());
            JSONObject body = readJson(exchange);

            recorded.add(new RecordedRequest(method, path, query, new JSONObject(body.toString()),
                    exchange.getRequestHeaders().getFirst("X-Request-ID"),
                    exchange.getRequestHeaders().getFirst("X-Signature") != null));
            if (applyScripted(exchange, method, path)) return;

            if (parts.length >= 3 && "restful".equals(parts[0]) && "v2".equals(parts[1])) {
                switch (parts[2]) {
                    case "accounts" -> accounts(exchange, method, parts);
                    case "domains" -> domains(exchange, method, parts, query, body);
                    case "orders" -> orders(exchange, method, parts, body);
                    case "contacts" -> contacts(exchange, method, parts, body);
                    case "aftermarket" -> aftermarket(exchange, method, parts, query);
                    case "aftermarkets" -> aftermarkets(exchange, method, parts, body);
                    case "watchlist" -> watchlist(exchange, method, parts, query, body);
                    default -> sendError(exchange, 404, "not_found");
                }
                return;
            }
            sendError(exchange, 404, "not_found");
        } catch (Exception exception) {
            sendError(exchange, 500, "stub_error: " + exception.getMessage());
        } finally {
            exchange.close();
        }
    }

    private boolean applyScripted(HttpExchange exchange, String method, String path) throws IOException {
        Scripted next = scripted.peek();
        if (next == null || !next.matches(method, path)) return false;
        scripted.poll();

        Reply reply = next.reply();
        if (reply.delayMillis() > 0) {
            try {
                Thread.sleep(reply.delayMillis());
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }
        if (reply.rawBody() != null) {
            sendRaw(exchange, reply.httpStatus(), reply.rawBody());
            return true;
        }
        JSONObject payload = new JSONObject().put("code", reply.code()).put("message", reply.message());
        if (reply.errorDescription() != null) {
            payload.put("error", new JSONObject().put("description", reply.errorDescription()));
        }
        sendJson(exchange, reply.httpStatus(), payload);
        return true;
    }

    private static String normalizePath(String path) {
        String normalized = path == null ? "" : path.trim();
        if (normalized.startsWith("/")) normalized = normalized.substring(1);
        while (normalized.endsWith("/")) normalized = normalized.substring(0, normalized.length() - 1);
        return normalized;
    }

    private void accounts(HttpExchange exchange, String method, String[] parts) throws IOException {
        if (method.equals("GET") && parts.length >= 4 && "info".equals(parts[3])) {
            JSONObject info = new JSONObject()
                    .put("username", "stub")
                    .put("forum_name", "stub")
                    .put("avatar_url", "")
                    .put("customer_since", "2026-01-01")
                    .put("account_lock", "off")
                    .put("custom_time_zone", "America/Sao_Paulo")
                    .put("total_spending", "0.00")
                    .put("price_level", "regular")
                    .put("account_balance", "1000.00")
                    .put("balance_list", new JSONArray()
                            .put(new JSONObject().put("currency", "USD").put("amount", "1000.00"))
                            .put(new JSONObject().put("currency", "BRL").put("amount", "5500.00")));
            sendOk(exchange, new JSONObject().put("account_info", info));
            return;
        }
        sendError(exchange, 404, "not_found");
    }

    private void domains(HttpExchange exchange, String method, String[] parts,
                         Map<String, String> query, JSONObject body) throws IOException {
        // /restful/v2/domains/{bulk_search|get_tld_price}
        if (parts.length == 4) {
            switch (parts[3]) {
                case "bulk_search" -> {
                    if (!method.equals("GET")) {
                        sendError(exchange, 405, "method_not_allowed");
                        return;
                    }
                    String list = query.getOrDefault("domain_name_list", "");
                    String currency = query.getOrDefault("currency", "USD");
                    JSONArray results = new JSONArray();
                    for (String domain : list.split(",")) {
                        String trimmed = domain.trim();
                        if (!trimmed.isEmpty()) results.put(searchResult(trimmed, currency));
                    }
                    sendOk(exchange, new JSONObject().put("domain_result_list", results));
                    return;
                }
                case "get_tld_price" -> {
                    if (!method.equals("GET")) {
                        sendError(exchange, 405, "method_not_allowed");
                        return;
                    }
                    sendOk(exchange, tldPriceList(query));
                    return;
                }
                default -> {
                    // /restful/v2/domains/{domain} → info
                    if (!method.equals("GET")) {
                        sendError(exchange, 405, "method_not_allowed");
                        return;
                    }
                    String domain = parts[3].toLowerCase(Locale.ROOT);
                    if (!state.known(domain)) {
                        sendError(exchange, 404, "domain_not_found");
                        return;
                    }
                    sendOk(exchange, new JSONObject().put("domain_info", state.info(domain)));
                    return;
                }
            }
        }

        if (parts.length < 5) {
            sendError(exchange, 404, "not_found");
            return;
        }

        String domain = parts[3].toLowerCase(Locale.ROOT);
        String action = parts[4];
        switch (action) {
            case "search" -> {
                String currency = query.getOrDefault("currency", "USD");
                sendOk(exchange, searchResult(domain, currency));
            }
            case "suggestion_search" -> {
                String[] tlds = query.getOrDefault("tlds", "com,net,org").split(",");
                int max = intQuery(query, "max_count", 10);
                String label = domain.contains(".")
                        ? domain.substring(0, domain.indexOf('.'))
                        : domain;
                JSONArray suggestions = new JSONArray();
                for (int i = 0; i < tlds.length && suggestions.length() < max; i++) {
                    String tld = tlds[i].trim();
                    if (tld.isEmpty()) continue;
                    suggestions.put(label + "." + tld);
                }
                sendOk(exchange, new JSONObject().put("domain_list", suggestions));
            }
            case "register" -> register(exchange, method, domain, body);
            case "transfer_in" -> transferIn(exchange, method, domain, body);
            case "transfer_status" -> transferStatus(exchange, method, domain, query);
            case "renew" -> {
                if (!method.equals("POST")) {
                    sendError(exchange, 405, "method_not_allowed");
                    return;
                }
                int duration = body.optInt("duration", 1);
                long expiration = Instant.now()
                        .plus(365L * Math.max(1, duration), ChronoUnit.DAYS)
                        .toEpochMilli();
                state.markRegistered(domain);
                sendOk(exchange, new JSONObject().put("expiration_date", expiration));
            }
            case "nameservers" -> {
                if (method.equals("GET")) {
                    if (!state.known(domain)) {
                        sendError(exchange, 404, "Can not find the [domain_name] in the account.");
                        return;
                    }
                    sendOk(exchange, state.nameserverList(domain));
                    return;
                }
                if (!method.equals("PUT")) {
                    sendError(exchange, 405, "method_not_allowed");
                    return;
                }
                List<String> nameservers = new ArrayList<>();
                JSONArray list = body.optJSONArray("nameserver_list");
                if (list != null) {
                    for (int i = 0; i < list.length(); i++) nameservers.add(list.optString(i));
                }
                state.nameservers.put(domain, nameservers);
                sendSuccess(exchange);
            }
            case "parking", "domain_forwarding", "privacy", "contacts" -> {
                if (!method.equals("PUT") && !method.equals("POST")) {
                    sendError(exchange, 405, "method_not_allowed");
                    return;
                }
                sendOk(exchange, new JSONObject());
            }
            case "cnnic_privacy" -> {
                if (parts.length >= 6 && "renew_option".equals(parts[5])) {
                    if (!method.equals("POST")) {
                        sendError(exchange, 405, "method_not_allowed");
                        return;
                    }
                    if (!body.has("enable_auto_renew")) {
                        sendError(exchange, 400, "enable_auto_renew_missing");
                        return;
                    }
                    sendOk(exchange, new JSONObject());
                    return;
                }
                if (method.equals("POST") || method.equals("PUT") || method.equals("DELETE")) {
                    sendOk(exchange, new JSONObject());
                    return;
                }
                sendError(exchange, 405, "method_not_allowed");
            }
            case "dnssec" -> {
                if (method.equals("GET")) {
                    sendOk(exchange, new JSONObject().put("dnssec_list", new JSONArray()));
                } else if (method.equals("PUT") || method.equals("DELETE")) {
                    sendOk(exchange, new JSONObject());
                } else {
                    sendError(exchange, 405, "method_not_allowed");
                }
            }
            case "domain_lock" -> {
                if (!method.equals("PUT")) {
                    sendError(exchange, 405, "method_not_allowed");
                    return;
                }
                sendOk(exchange, new JSONObject());
            }
            case "transfer_auth_code" -> {
                if (!method.equals("GET")) {
                    sendError(exchange, 405, "method_not_allowed");
                    return;
                }
                sendOk(exchange, new JSONObject().put("auth_code", "STUB-" + domain));
            }
            case "renew_option", "folders", "push", "accept_push", "restore", "appraisal" -> {
                if (method.equals("GET") && action.equals("appraisal")) {
                    sendOk(exchange, new JSONObject()
                            .put("appraisal_price", "$100.00")
                            .put("minimum_valuation", "$50.00")
                            .put("maximum_valuation", "$150.00")
                            .put("type", "normal"));
                } else {
                    sendOk(exchange, new JSONObject());
                }
            }
            default -> sendError(exchange, 404, "not_found");
        }
    }

    /**
     * Contrato: {@code 200/202} sem {@code data}. Regras de erro do contrato
     * oficial: duração diferente de 1 e auth_code ausente (400), premium sem
     * {@code transfer_premium} e transferência já em andamento (409). Um auth
     * code inválido é aceito aqui e falha depois, como no registrador real.
     */
    private void transferIn(HttpExchange exchange, String method, String domain, JSONObject body)
            throws IOException {
        if (!method.equals("POST")) {
            sendError(exchange, 405, "method_not_allowed");
            return;
        }
        JSONObject request = body.optJSONObject("domain");
        if (request == null) {
            sendError(exchange, 400, "The required parameter domain is missing.");
            return;
        }
        if (request.optInt("duration", 1) != 1) {
            sendError(exchange, 400, "The value for parameter duration can only be 1.");
            return;
        }
        String authCode = request.optString("auth_code", null);
        if (authCode == null || authCode.isBlank()) {
            sendError(exchange, 400, "The required parameter auth_code is missing.");
            return;
        }
        if (PREMIUM.contains(domain) && !body.optBoolean("transfer_premium", false)) {
            sendError(exchange, 409, "This domain is a premium domain, please specify transfer premium.");
            return;
        }
        if (state.hasTransferInProgress(domain)) {
            sendError(exchange, 409,
                    "There is already a transfer request in progress for the domain " + domain + ".");
            return;
        }

        long now = Instant.now().toEpochMilli();
        int orderId = state.orderSeq.incrementAndGet();
        JSONObject transfer = new JSONObject()
                .put("order_id", String.valueOf(orderId))
                .put("transfer_status", "waiting")
                .put("failed_reason", "")
                .put("expiration_date", 0)
                .put("order_created_date", now)
                .put("order_completed_date", 0);
        state.transfers.computeIfAbsent(domain, key -> new CopyOnWriteArrayList<>()).add(transfer);
        state.addOrder(orderId, "transfer", domain, "Processing");

        sendJson(exchange, state.transferResponds202 ? 202 : 200, new JSONObject()
                .put("code", state.transferResponds202 ? "202" : "200")
                .put("message", state.transferResponds202 ? "Accepted" : "Success"));
    }

    /** Contrato: {@code domain_transfer_status_list}; sem pedido em andamento responde 404. */
    private void transferStatus(HttpExchange exchange, String method, String domain,
                                Map<String, String> query) throws IOException {
        if (!method.equals("GET")) {
            sendError(exchange, 405, "method_not_allowed");
            return;
        }
        String type = query.getOrDefault("transfer_type", "");
        if (!type.equalsIgnoreCase("in") && !type.equalsIgnoreCase("away")) {
            sendError(exchange, 400, "The value for parameter transfer_type is invalid.");
            return;
        }
        List<JSONObject> orders = state.transfers.get(domain);
        if (orders == null || orders.isEmpty()) {
            sendError(exchange, 404, "Can not find the transferring order in the domain.");
            return;
        }
        JSONArray list = new JSONArray();
        for (JSONObject order : orders) list.put(new JSONObject(order.toString()));
        sendOk(exchange, new JSONObject().put("domain_transfer_status_list", list));
    }

    private void register(HttpExchange exchange, String method, String domain, JSONObject body)
            throws IOException {
        if (!method.equals("POST")) {
            sendError(exchange, 405, "method_not_allowed");
            return;
        }
        String requested = body.optString("domain_name", domain).toLowerCase(Locale.ROOT);
        if (state.taken.contains(requested) && !state.registered.contains(requested)) {
            sendError(exchange, 400, "domain_not_available");
            return;
        }

        if (state.registerInvestigation) {
            int orderId = state.orderSeq.incrementAndGet();
            state.addOrder(orderId, "register", requested, "Under Investigation");
            sendError(exchange, 500, "Domain requires further investigation: order created " + orderId + ".");
            return;
        }

        state.markRegistered(requested);
        long expiration = Instant.now().plus(365, ChronoUnit.DAYS).toEpochMilli();
        sendOk(exchange, new JSONObject()
                .put("domain_name", requested)
                .put("expiration_date", expiration));
    }

    /**
     * {@code GET /orders/{id}} segue o contrato oficial ({@code order_status} e
     * {@code order_status_item_list} no nível de {@code data}); {@code GET /orders}
     * devolve {@code order_list}. Um id desconhecido responde sucesso sem dados.
     */
    private void orders(HttpExchange exchange, String method, String[] parts, JSONObject body)
            throws IOException {
        if (parts.length >= 6) {
            String action = parts[5];
            if ("cancel_transfer".equals(action)) {
                cancelTransfer(exchange, method, parts[3], body);
                return;
            }
            if ("update_transfer_auth_code".equals(action) || "authorize_transfer_away".equals(action)) {
                sendSuccess(exchange);
                return;
            }
        }
        if (!method.equals("GET")) {
            sendOk(exchange, new JSONObject());
            return;
        }
        if (parts.length >= 4) {
            JSONObject order = state.orderById(parts[3]);
            if (order != null) sendOk(exchange, state.orderStatusView(order));
            else sendSuccess(exchange);
            return;
        }
        JSONArray list = new JSONArray();
        for (JSONObject order : state.orders.values()) list.put(new JSONObject(order.toString()));
        sendOk(exchange, new JSONObject().put("order_list", list));
    }

    private void cancelTransfer(HttpExchange exchange, String method, String rawOrderId,
                                JSONObject body) throws IOException {
        if (!method.equals("POST")) {
            sendError(exchange, 405, "method_not_allowed");
            return;
        }
        JSONObject order = state.orderById(rawOrderId);
        if (order == null) {
            sendError(exchange, 404, "No order found.");
            return;
        }
        String domain = state.orderDomains.get(order.getInt("order_id"));
        JSONObject transfer = state.latestTransfer(domain);
        if (transfer == null) {
            sendError(exchange, 409, "The domain transfer has already started.");
            return;
        }
        String status = transfer.getString("transfer_status");
        if (TERMINAL_TRANSFER.contains(status)) {
            sendError(exchange, 409,
                    "The domain transfer can not be cancelled, transfer status: " + status);
            return;
        }
        state.setTransferStatus(domain, "Cancelled", null);
        state.completeOrder(order.getInt("order_id"), "Cancelled");
        sendSuccess(exchange);
    }

    private void contacts(HttpExchange exchange, String method, String[] parts, JSONObject body)
            throws IOException {
        if (parts.length == 3) {
            if (method.equals("POST")) {
                int id = state.contactSeq.incrementAndGet();
                JSONObject contact = body.optJSONObject("contact");
                if (contact == null) contact = new JSONObject();
                JSONObject stored = new JSONObject(contact.toString()).put("contact_id", id);
                state.contacts.put(id, stored);
                sendOk(exchange, new JSONObject().put("contact_id", id));
                return;
            }
            if (method.equals("GET")) {
                sendOk(exchange, new JSONObject().put("contact_list", new JSONArray(state.contacts.values())));
                return;
            }
        }
        if (parts.length >= 5) {
            int id;
            try {
                id = Integer.parseInt(parts[3]);
            } catch (NumberFormatException exception) {
                sendError(exchange, 400, "invalid_contact_id");
                return;
            }
            if (state.contacts.get(id) == null) {
                sendError(exchange, 404, "contact_not_found");
                return;
            }
            switch (parts[4]) {
                case "get_kyc_info" -> {
                    if (!method.equals("GET")) {
                        sendError(exchange, 405, "method_not_allowed");
                        return;
                    }
                    sendOk(exchange, new JSONObject()
                            .put("kyc_status", "NOT_STARTED")
                            .put("kyc_verification_url", ""));
                }
                case "create_kyc_request" -> {
                    if (!method.equals("POST")) {
                        sendError(exchange, 405, "method_not_allowed");
                        return;
                    }
                    String type = body.optString("type", "");
                    if (type.isEmpty()) {
                        sendError(exchange, 400, "type_missing");
                        return;
                    }
                    sendOk(exchange, new JSONObject()
                            .put("kyc_status", "ACTION_REQUIRED")
                            .put("kyc_verification_url",
                                    "https://www.dynadot.com/account/kyc_verify.html?code=stub"));
                }
                default -> sendError(exchange, 404, "not_found");
            }
            return;
        }
        if (parts.length >= 4) {
            int id;
            try {
                id = Integer.parseInt(parts[3]);
            } catch (NumberFormatException exception) {
                sendError(exchange, 400, "invalid_contact_id");
                return;
            }
            switch (method) {
                case "GET" -> {
                    JSONObject contact = state.contacts.get(id);
                    if (contact == null) {
                        sendError(exchange, 404, "contact_not_found");
                    } else {
                        sendOk(exchange, new JSONObject().put("contact", contact));
                    }
                }
                case "PUT" -> {
                    JSONObject contact = body.optJSONObject("contact");
                    if (contact == null) contact = new JSONObject();
                    state.contacts.put(id, new JSONObject(contact.toString()).put("contact_id", id));
                    sendOk(exchange, new JSONObject().put("contact_id", id));
                }
                case "DELETE" -> {
                    state.contacts.remove(id);
                    sendOk(exchange, new JSONObject());
                }
                default -> sendError(exchange, 405, "method_not_allowed");
            }
            return;
        }
        sendError(exchange, 404, "not_found");
    }

    // ------------------------------------------------------------------ //
    // Respostas
    // ------------------------------------------------------------------ //

    private JSONObject searchResult(String domain, String currency) {
        boolean taken = state.taken.contains(domain) || state.registered.contains(domain);
        return new JSONObject()
                .put("domain_name", domain)
                .put("available", taken ? "no" : "Yes")
                .put("premium", "no")
                .put("show_price", "yes")
                .put("source", "registry")
                .put("confidence", "high")
                .put("price_list", priceList(domain, currency));
    }

    private JSONArray priceList(String domain, String currency) {
        double registration = priceFor(domain);
        return new JSONArray().put(new JSONObject()
                .put("currency", currency)
                .put("unit", "0/1 year")
                .put("registration_price", money(currency, registration))
                .put("renewal_price", money(currency, registration + 2.0))
                .put("transfer_price", money(currency, registration))
                .put("restore_price", money(currency, registration + 20.0)));
    }

    private JSONObject tldPriceList(Map<String, String> query) {
        int page = intQuery(query, "page", 1);
        JSONArray prices = new JSONArray();
        if (page <= 1) {
            String currency = query.getOrDefault("currency", "USD");
            String requested = query.get("tlds");
            Set<String> filter = requested == null || requested.isBlank()
                    ? TLD_PRICES.keySet()
                    : new java.util.HashSet<>(java.util.Arrays.asList(requested.split(",")));
            for (Map.Entry<String, Double> entry : TLD_PRICES.entrySet()) {
                String tld = entry.getKey();
                if (!filter.contains(tld) && !filter.contains("." + tld)) continue;
                prices.put(new JSONObject()
                        .put("tld", "." + tld)
                        .put("currency", currency)
                        .put("unit", "0/1 year")
                        .put("price_unit", "0/1 year")
                        .put("registration_price", money(currency, entry.getValue()))
                        .put("renewal_price", money(currency, entry.getValue() + 2.0))
                        .put("transfer_price", money(currency, entry.getValue()))
                        .put("restore_price", money(currency, entry.getValue() + 20.0))
                        .put("support_privacy", "yes")
                        .put("max_duration", 10)
                        .put("min_duration", 1));
            }
        }
        return new JSONObject()
                .put("page", page)
                .put("page_size", prices.length())
                .put("sort", "")
                .put("price_level", "regular")
                .put("currency", query.getOrDefault("currency", "USD"))
                .put("show_multi_year_price", false)
                .put("tld_price_list", prices);
    }

    private static double priceFor(String domain) {
        int dot = domain.lastIndexOf('.');
        String tld = dot >= 0 ? domain.substring(dot + 1).toLowerCase(Locale.ROOT) : "com";
        return TLD_PRICES.getOrDefault(tld, 19.99);
    }

    private static String money(String currency, double value) {
        double amount = "BRL".equalsIgnoreCase(currency) ? value * 5.0 : value;
        String formatted = String.format(Locale.ROOT, "%.2f", amount);
        return "BRL".equalsIgnoreCase(currency) ? "R$" + formatted : "$" + formatted;
    }

    private static int intQuery(Map<String, String> query, String key, int fallback) {
        try {
            return Integer.parseInt(query.getOrDefault(key, String.valueOf(fallback)));
        } catch (NumberFormatException exception) {
            return fallback;
        }
    }

    // ------------------------------------------------------------------ //
    // HTTP helpers
    // ------------------------------------------------------------------ //

    private static JSONObject readJson(HttpExchange exchange) throws IOException {
        try (InputStream input = exchange.getRequestBody()) {
            byte[] bytes = input.readAllBytes();
            if (bytes.length == 0) return new JSONObject();
            try {
                return new JSONObject(new String(bytes, StandardCharsets.UTF_8));
            } catch (Exception exception) {
                throw new IOException("JSON inválido", exception);
            }
        }
    }

    private static Map<String, String> query(URI uri) {
        Map<String, String> values = new LinkedHashMap<>();
        String raw = uri.getRawQuery();
        if (raw == null || raw.isBlank()) return values;
        for (String pair : raw.split("&")) {
            int equals = pair.indexOf('=');
            String key = equals >= 0 ? pair.substring(0, equals) : pair;
            String value = equals >= 0 ? pair.substring(equals + 1) : "";
            values.put(urlDecode(key), urlDecode(value));
        }
        return values;
    }

    private static String urlDecode(String value) {
        return URLDecoder.decode(value, StandardCharsets.UTF_8);
    }

    // ------------------------------------------------------------------ //
    // Aftermarket
    // ------------------------------------------------------------------ //

    /**
     * Rotas suportadas: {@code DELETE /aftermarket/other_registrar/domains/{domain_name}}.
     * Não há estado persistido para domínios de outros registradores neste stub; a
     * remoção é idempotente e responde 200.
     */
    private void aftermarket(HttpExchange exchange, String method, String[] parts,
                             Map<String, String> query) throws IOException {
        // restful/v2/aftermarket/other_registrar/domains/{domain_name}
        if (parts.length == 6
                && "other_registrar".equals(parts[3])
                && "domains".equals(parts[4])) {
            if (!method.equals("DELETE")) {
                sendError(exchange, 405, "method_not_allowed");
                return;
            }
            String domain = parts[5];
            if (domain.isBlank()) {
                sendError(exchange, 400, "domain_name_missing");
                return;
            }
            sendOk(exchange, new JSONObject());
            return;
        }
        // restful/v2/aftermarket/listings
        if (parts.length == 4 && "listings".equals(parts[3])) {
            if (!method.equals("GET")) {
                sendError(exchange, 405, "method_not_allowed");
                return;
            }
            JSONArray items = new JSONArray();
            String requestedTlds = query.get("tlds");
            Set<String> tlds = requestedTlds == null || requestedTlds.isBlank()
                    ? Set.of()
                    : new java.util.HashSet<>(java.util.Arrays.asList(requestedTlds.split(",")));
            int minLength = intQuery(query, "min_length", 0);
            int maxLength = intQuery(query, "max_length", Integer.MAX_VALUE);
            for (String domain : List.of("example.com", "example.net", "example.org")) {
                int dot = domain.lastIndexOf('.');
                String tld = dot >= 0 ? domain.substring(dot + 1) : "";
                int length = dot >= 0 ? dot : domain.length();
                if (!tlds.isEmpty() && !tlds.contains(tld) && !tlds.contains("." + tld)) continue;
                if (length < minLength || length > maxLength) continue;
                items.put(new JSONObject()
                        .put("listing_id", items.length() + 1)
                        .put("domain", domain)
                        .put("price", "$12.88"));
            }
            sendOk(exchange, new JSONObject()
                    .put("total", items.length())
                    .put("listing_item_list", items));
            return;
        }
        sendError(exchange, 404, "not_found");
    }

    private void watchlist(HttpExchange exchange, String method, String[] parts,
                           Map<String, String> query, JSONObject body) throws IOException {
        // restful/v2/watchlist/domains
        if (parts.length < 4 || !"domains".equals(parts[3])) {
            sendError(exchange, 404, "not_found");
            return;
        }
        if (parts.length == 4) {
            if (method.equals("POST")) {
                JSONArray names = body.optJSONArray("domain_name_list");
                if (names == null || names.isEmpty()) {
                    sendError(exchange, 400, "domain_name_list_missing");
                    return;
                }
                JSONArray watchIds = new JSONArray();
                JSONArray existing = new JSONArray();
                for (int i = 0; i < names.length(); i++) {
                    String domain = names.optString(i, "").toLowerCase(Locale.ROOT);
                    if (domain.isEmpty()) continue;
                    Integer found = null;
                    for (JSONObject entry : state.watchlist.values()) {
                        if (domain.equals(entry.optString("domain_name"))) {
                            found = entry.getInt("watch_id");
                            break;
                        }
                    }
                    if (found != null) {
                        existing.put(domain);
                        continue;
                    }
                    int id = state.watchSeq.incrementAndGet();
                    JSONObject entry = new JSONObject()
                            .put("watch_id", id)
                            .put("domain_name", domain)
                            .put("watch_domain_type", "available")
                            .put("status", "active")
                            .put("registrar", "Dynadot")
                            .put("tld", domain.contains(".")
                                    ? domain.substring(domain.lastIndexOf('.') + 1) : "")
                            .put("nameserver_list", new JSONArray())
                            .put("note", "");
                    state.watchlist.put(id, entry);
                    watchIds.put(id);
                }
                sendOk(exchange, new JSONObject()
                        .put("watch_id_list", watchIds)
                        .put("existing_domain_name_list", existing));
                return;
            }
            if (method.equals("GET")) {
                JSONArray items = new JSONArray();
                int total = 0;
                for (JSONObject entry : state.watchlist.values()) {
                    if (!matchesWatchlistQuery(entry, query)) continue;
                    total++;
                    items.put(entry);
                }
                int page = Math.max(1, intQuery(query, "page", 1));
                int pageSize = Math.max(1, intQuery(query, "page_size", 10));
                int from = Math.min(items.length(), (page - 1) * pageSize);
                int to = Math.min(items.length(), from + pageSize);
                JSONArray pageItems = new JSONArray();
                for (int i = from; i < to; i++) pageItems.put(items.get(i));
                sendOk(exchange, new JSONObject()
                        .put("watch_domain_list", pageItems)
                        .put("total", total));
                return;
            }
            sendError(exchange, 405, "method_not_allowed");
            return;
        }

        int watchId;
        try {
            watchId = Integer.parseInt(parts[4]);
        } catch (NumberFormatException exception) {
            sendError(exchange, 400, "invalid_watch_id");
            return;
        }
        JSONObject entry = state.watchlist.get(watchId);
        if (entry == null) {
            sendError(exchange, 404, "watchlist_domain_not_found");
            return;
        }
        if (parts.length == 5) {
            switch (method) {
                case "GET" -> sendOk(exchange, new JSONObject().put("watch_domain", entry));
                case "PUT" -> {
                    entry.put("last_updated", Instant.now().toEpochMilli());
                    sendOk(exchange, new JSONObject());
                }
                case "DELETE" -> {
                    if (!body.has("confirm_delete_backorder")) {
                        sendError(exchange, 400, "confirm_delete_backorder_missing");
                        return;
                    }
                    state.watchlist.remove(watchId);
                    sendOk(exchange, new JSONObject());
                }
                default -> sendError(exchange, 405, "method_not_allowed");
            }
            return;
        }
        if (parts.length == 6 && ("active".equals(parts[5]) || "inactive".equals(parts[5]))) {
            if (!method.equals("PUT")) {
                sendError(exchange, 405, "method_not_allowed");
                return;
            }
            if ("inactive".equals(parts[5]) && !body.has("confirm_delete_backorder")) {
                sendError(exchange, 400, "confirm_delete_backorder_missing");
                return;
            }
            entry.put("status", parts[5]);
            sendOk(exchange, new JSONObject());
            return;
        }
        sendError(exchange, 404, "not_found");
    }

    private static boolean matchesWatchlistQuery(JSONObject entry, Map<String, String> query) {
        String domain = entry.optString("domain_name", "");
        String registrar = query.get("registrar");
        if (registrar != null && !registrar.isBlank()
                && !registrar.equalsIgnoreCase(entry.optString("registrar", ""))) return false;
        String tld = query.get("tld");
        if (tld != null && !tld.isBlank()) {
            String normalized = tld.startsWith(".") ? tld.substring(1) : tld;
            if (!domain.endsWith("." + normalized)) return false;
        }
        String type = query.get("watch_domain_type");
        if (type != null && !type.isBlank() && !"all".equals(type)
                && !type.equals(entry.optString("watch_domain_type", ""))) return false;
        String keyWord = query.get("key_word");
        if (keyWord != null && !keyWord.isBlank()
                && !domain.contains(keyWord.toLowerCase(Locale.ROOT))) return false;
        String nameserver = query.get("nameserver");
        if (nameserver != null && !nameserver.isBlank()) {
            JSONArray list = entry.optJSONArray("nameserver_list");
            boolean found = false;
            if (list != null) {
                for (int i = 0; i < list.length(); i++) {
                    if (nameserver.equalsIgnoreCase(list.optString(i))) {
                        found = true;
                        break;
                    }
                }
            }
            if (!found) return false;
        }
        return true;
    }

    /**
     * Rotas suportadas: {@code PUT /aftermarkets/domains/{domain_name}/for_sales}.
     *
     * <p>O contrato da Dynadot publica este comando no plural ({@code aftermarkets}),
     * diferente dos demais comandos de aftermarket. O stub apenas ecoa os dados do
     * anúncio; não há estado de venda associado ao domínio.
     */
    private void aftermarkets(HttpExchange exchange, String method, String[] parts, JSONObject body) throws IOException {
        // restful/v2/aftermarkets/domains/{domain_name}/for_sales
        if (parts.length == 6
                && "domains".equals(parts[3])
                && "for_sales".equals(parts[5])) {
            if (!method.equals("PUT")) {
                sendError(exchange, 405, "method_not_allowed");
                return;
            }
            String domain = parts[4];
            if (domain.isBlank()) {
                sendError(exchange, 400, "domain_name_missing");
                return;
            }
            JSONObject data = new JSONObject()
                    .put("domain_name", domain)
                    .put("for_sale_type", body.optString("for_sale_type", ""));
            if (body.has("domain_camel_case")) {
                data.put("domain_camel_case", body.optString("domain_camel_case", ""));
            }
            sendOk(exchange, data);
            return;
        }
        sendError(exchange, 404, "not_found");
    }

    private static void sendOk(HttpExchange exchange, Object data) throws IOException {
        sendJson(exchange, 200, new JSONObject()
                .put("code", "200")
                .put("message", "OK")
                .put("data", data));
    }

    /** Sucesso sem {@code data}, como no contrato de comandos que só devolvem código/mensagem. */
    private static void sendSuccess(HttpExchange exchange) throws IOException {
        sendJson(exchange, 200, new JSONObject().put("code", "200").put("message", "Success"));
    }

    private static void sendRaw(HttpExchange exchange, int status, String body) throws IOException {
        byte[] payload = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, payload.length == 0 ? -1 : payload.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(payload);
        }
    }

    /** Erro no formato do contrato: {@code code}, {@code message} e {@code error.description}. */
    private static void sendError(HttpExchange exchange, int status, String description) throws IOException {
        sendJson(exchange, status, new JSONObject()
                .put("code", String.valueOf(status))
                .put("message", reasonPhrase(status))
                .put("error", new JSONObject().put("description", description)));
    }

    private static String reasonPhrase(int status) {
        return status == 429 ? "Too many requests"
                : status == 409 ? "Conflict"
                : status >= 500 ? "Internal Server Error"
                : status == 401 ? "Unauthorized"
                : status == 402 ? "Payment Required"
                : status == 403 ? "Forbidden"
                : status == 404 ? "Not Found" : "Bad Request";
    }

    private static void sendJson(HttpExchange exchange, int status, JSONObject body) throws IOException {
        byte[] payload = body.toString().getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, payload.length);
        try (OutputStream output = exchange.getResponseBody()) {
            output.write(payload);
        }
    }

    private void printBanner() {
        System.out.println();
        System.out.println("============================================================");
        System.out.println(" DYNADOT4J STUB - SOMENTE TESTE");
        System.out.println(" Aceita QUALQUER credencial e nao fala com a Dynadot.");
        System.out.println(" Estado em memoria: some quando o processo fecha.");
        System.out.println(" Escutando em " + baseUrl);
        System.out.println(" NUNCA exponha este processo fora da maquina de desenvolvimento.");
        System.out.println("============================================================");
        System.out.println();
    }

    // ------------------------------------------------------------------ //
    // Args / Config
    // ------------------------------------------------------------------ //

    private static boolean contains(String[] args, String value) {
        for (String arg : args) if (value.equals(arg)) return true;
        return false;
    }

    static Config parseArgs(String[] args) {
        String host = DEFAULT_HOST;
        int port = DEFAULT_PORT;
        boolean quiet = false;
        boolean allowRemote = false;
        for (int i = 0; i < args.length; i++) {
            String option = args[i];
            String value = null;
            int equals = option.indexOf('=');
            if (equals > 0) {
                value = option.substring(equals + 1);
                option = option.substring(0, equals);
            }
            switch (option) {
                case "--port" -> {
                    if (value == null) value = requireNext(args, ++i, option);
                    port = parsePort(value);
                }
                case "--host" -> {
                    if (value == null) value = requireNext(args, ++i, option);
                    host = value;
                }
                case "--quiet" -> quiet = true;
                case "--allow-remote" -> allowRemote = true;
                default -> throw new IllegalArgumentException("argumento desconhecido: " + option);
            }
        }
        return new Config(host, port, quiet, allowRemote);
    }

    private static String requireNext(String[] args, int index, String option) {
        if (index >= args.length) throw new IllegalArgumentException(option + " exige um valor");
        return args[index];
    }

    private static int parsePort(String value) {
        try {
            int port = Integer.parseInt(value);
            if (port < 0 || port > 65535) throw new NumberFormatException();
            return port;
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("porta inválida: " + value);
        }
    }

    private static void printUsage() {
        System.out.println("""
                Uso: java -jar dynadot4j-stub.jar [opcoes]

                Opcoes:
                  --host <host>       bind (default 127.0.0.1; loopback obrigatorio)
                  --port <porta>      porta (default 9006; 0 = livre)
                  --quiet             nao imprime banner nem uma linha por requisicao
                  --allow-remote      permite bind fora de loopback (nao recomendado)
                  -h, --help          esta ajuda

                Exemplo:
                  java -jar dynadot4j-stub.jar --port 9006
                """);
    }

    public record Config(String host, int port, boolean quiet, boolean allowRemote) {
        public Config {
            if (host == null || host.isBlank()) host = DEFAULT_HOST;
            if (port < 0 || port > 65535) throw new IllegalArgumentException("porta inválida: " + port);
        }

        public static Config defaults() {
            return new Config(DEFAULT_HOST, DEFAULT_PORT, false, false);
        }
    }

    /**
     * Resposta scriptada para uma chamada. {@code rawBody} não nulo envia o corpo
     * literal (ex.: HTML ou JSON inválido) como {@code text/plain}.
     */
    public record Reply(int httpStatus, String code, String message, String errorDescription,
                        long delayMillis, String rawBody) {

        public static Reply error(int status, String description) {
            return new Reply(status, String.valueOf(status), reasonPhrase(status), description, 0, null);
        }

        public static Reply rateLimited() {
            return error(429, "Too many requests. Rate limit exceeded. Please try again after 60 seconds.");
        }

        public static Reply raw(int status, String body) {
            return new Reply(status, null, null, null, 0, body);
        }

        public Reply afterDelay(long millis) {
            return new Reply(httpStatus, code, message, errorDescription, millis, rawBody);
        }
    }

    /** Requisição recebida pelo stub. {@code body} é um JSON vazio quando não há corpo. */
    public record RecordedRequest(String method, String path, Map<String, String> query, JSONObject body,
                                  String requestId, boolean signed) {
        public boolean hasBody() {
            return body != null && !body.isEmpty();
        }
    }

    private record Scripted(String method, String path, Reply reply) {
        boolean matches(String requestMethod, String requestPath) {
            return method.equalsIgnoreCase(requestMethod) && path.equals(normalizePath(requestPath));
        }
    }

    // ------------------------------------------------------------------ //
    // Estado em memória
    // ------------------------------------------------------------------ //

    private static final class State {
        private final Set<String> taken = ConcurrentHashMap.newKeySet();
        private final Set<String> registered = ConcurrentHashMap.newKeySet();
        private final Map<String, List<String>> nameservers = new ConcurrentHashMap<>();
        /** Pedidos por id, com as chaves do contrato oficial do {@code order_get_history}. */
        private final ConcurrentSkipListMap<Integer, JSONObject> orders = new ConcurrentSkipListMap<>();
        private final Map<Integer, String> orderKinds = new ConcurrentHashMap<>();
        private final Map<Integer, String> orderDomains = new ConcurrentHashMap<>();
        /** Transferências de entrada por domínio, na ordem de criação. */
        private final Map<String, List<JSONObject>> transfers = new ConcurrentHashMap<>();
        private final Map<Integer, JSONObject> contacts = new ConcurrentHashMap<>();
        private final Map<Integer, JSONObject> watchlist = new ConcurrentHashMap<>();
        private final AtomicInteger orderSeq = new AtomicInteger(1000);
        private final AtomicInteger contactSeq = new AtomicInteger(1);
        private final AtomicInteger watchSeq = new AtomicInteger(0);
        private volatile boolean registerInvestigation;
        private volatile boolean transferResponds202;

        private State() {
            taken.addAll(DEFAULT_TAKEN);
        }

        private boolean known(String domain) {
            return taken.contains(domain) || registered.contains(domain);
        }

        /** Põe o domínio na conta com um pedido de registro concluído. */
        private void markRegistered(String domain) {
            registered.add(domain);
            addOrder(orderSeq.incrementAndGet(), "register", domain, "Completed");
        }

        private void addOrder(int orderId, String kind, String domain, String status) {
            JSONObject item = new JSONObject()
                    .put("type", "transfer".equals(kind) ? "Domain Transfer" : "Domain Registration")
                    .put("name", domain)
                    .put("duration", 1)
                    .put("cost", "$12.99")
                    .put("status", status);
            JSONObject order = new JSONObject()
                    .put("order_id", orderId)
                    .put("submitted_time", Instant.now().toEpochMilli())
                    .put("currency", "USD")
                    .put("total_cost", "$12.99")
                    .put("total_paid", "$12.99")
                    .put("payment_method", "Account Balance")
                    .put("status", status)
                    .put("order_item", new JSONArray().put(item));
            orders.put(orderId, order);
            orderKinds.put(orderId, kind);
            orderDomains.put(orderId, domain);
        }

        private JSONObject orderById(String rawOrderId) {
            int orderId;
            try {
                orderId = Integer.parseInt(rawOrderId);
            } catch (NumberFormatException exception) {
                return null;
            }
            return orders.get(orderId);
        }

        /** Forma do {@code order_get_status}: um único pedido em {@code data}. */
        private JSONObject orderStatusView(JSONObject order) {
            JSONObject item = order.getJSONArray("order_item").getJSONObject(0);
            return new JSONObject()
                    .put("order_id", order.getInt("order_id"))
                    .put("order_status", order.getString("status"))
                    .put("order_status_item_list", new JSONArray().put(new JSONObject()
                            .put("type", item.getString("type"))
                            .put("name", item.getString("name"))
                            .put("duration", item.getInt("duration"))
                            .put("cost", item.getString("cost"))
                            .put("status", item.getString("status"))));
        }

        private void completeOrder(int orderId, String status) {
            JSONObject order = orders.get(orderId);
            if (order == null) return;
            order.put("status", status);
            order.getJSONArray("order_item").getJSONObject(0).put("status", status);
            if ("register".equals(orderKinds.get(orderId)) && "Completed".equalsIgnoreCase(status)) {
                registered.add(orderDomains.get(orderId));
            }
        }

        private JSONObject latestTransfer(String domain) {
            List<JSONObject> list = transfers.get(domain);
            return list == null || list.isEmpty() ? null : list.get(list.size() - 1);
        }

        private boolean hasTransferInProgress(String domain) {
            List<JSONObject> list = transfers.get(domain);
            return list != null && list.stream()
                    .anyMatch(order -> !TERMINAL_TRANSFER.contains(order.optString("transfer_status")));
        }

        private void setTransferStatus(String domain, String status, @Nullable String failedReason) {
            JSONObject transfer = latestTransfer(domain);
            if (transfer == null) return;

            long now = Instant.now().toEpochMilli();
            transfer.put("transfer_status", status);
            if (failedReason != null) transfer.put("failed_reason", failedReason);
            if (TERMINAL_TRANSFER.contains(status)) transfer.put("order_completed_date", now);
            if ("Transferred".equals(status)) {
                // o domínio passa a pertencer à conta, sem criar um pedido de registro
                transfer.put("expiration_date", now + 365L * 24 * 60 * 60 * 1000);
                registered.add(domain);
            }
            completeOrder(Integer.parseInt(transfer.getString("order_id")),
                    "Transferred".equals(status) ? "Completed" : status);
        }

        private JSONObject nameserverList(String domain) {
            List<String> servers = nameservers.getOrDefault(domain,
                    List.of("ns1.dynadot.com", "ns2.dynadot.com"));
            JSONArray list = new JSONArray();
            for (String server : servers) {
                list.put(new JSONObject().put("server_name", server).put("ip_list", new JSONArray()));
            }
            return new JSONObject().put("glue_type", "").put("nameserver_list", list);
        }

        private JSONObject info(String domain) {
            List<String> ns = nameservers.getOrDefault(domain,
                    List.of("ns1.dynadot.com", "ns2.dynadot.com"));
            JSONObject nameServerSettings = new JSONObject()
                    .put("type", "Dynadot DNS")
                    .put("with_ads", "no")
                    .put("forward_to", "")
                    .put("forward_type", "")
                    .put("website_title", "")
                    .put("ttl", "0")
                    .put("email_forwarding", new JSONObject().put("type", ""));
            JSONObject glue = new JSONObject()
                    .put("name_server_settings", nameServerSettings)
                    .put("glue_type", "")
                    .put("forward_to", "")
                    .put("forward_type", "");
            JSONObject info = new JSONObject()
                    .put("domain_name", domain)
                    .put("expiration_date", Instant.now().plus(365, ChronoUnit.DAYS).toEpochMilli())
                    .put("registration_date", Instant.now().toEpochMilli())
                    .put("registrant_contact_id", 1)
                    .put("admin_contact_id", 1)
                    .put("technical_contact_id", 1)
                    .put("billing_contact_id", 1)
                    .put("locked", "yes")
                    .put("disabled", "no")
                    .put("udrp_locked", "no")
                    .put("registrant_unverified", "no")
                    .put("hold", "no")
                    .put("privacy", "off")
                    .put("is_for_sale", "no")
                    .put("renew_option", "Don't Renew")
                    .put("note", "")
                    .put("folder_id", 0)
                    .put("folder_name", "")
                    .put("status", "active")
                    .put("transfer_lock_end_date", 0)
                    .put("glue_info", glue)
                    .put("name_server_list", new JSONArray(ns));
            return info;
        }
    }
}

