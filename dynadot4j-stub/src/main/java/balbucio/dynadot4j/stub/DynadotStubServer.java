package balbucio.dynadot4j.stub;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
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

    private final HttpServer http;
    private final ExecutorService executor;
    private final Config config;
    private final State state = new State();
    private final CountDownLatch stopped = new CountDownLatch(1);
    private final String baseUrl;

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

            if (parts.length >= 3 && "restful".equals(parts[0]) && "v2".equals(parts[1])) {
                switch (parts[2]) {
                    case "accounts" -> accounts(exchange, method, parts);
                    case "domains" -> domains(exchange, method, parts, query, body);
                    case "orders" -> orders(exchange, method, parts);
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
            case "renew" -> {
                if (!method.equals("POST")) {
                    sendError(exchange, 405, "method_not_allowed");
                    return;
                }
                int duration = body.optInt("duration", 1);
                long expiration = Instant.now()
                        .plus(365L * Math.max(1, duration), ChronoUnit.DAYS)
                        .toEpochMilli();
                state.register(domain);
                sendOk(exchange, new JSONObject().put("expiration_date", expiration));
            }
            case "nameservers" -> {
                if (!method.equals("PUT")) {
                    sendError(exchange, 405, "method_not_allowed");
                    return;
                }
                List<String> nameservers = new ArrayList<>();
                JSONArray list = body.optJSONArray("name_server_list");
                if (list != null) {
                    for (int i = 0; i < list.length(); i++) nameservers.add(list.optString(i));
                }
                state.nameservers.put(domain, nameservers);
                sendOk(exchange, new JSONObject());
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
                    sendOk(exchange, new JSONObject().put("appraisal_price", "$100.00"));
                } else {
                    sendOk(exchange, new JSONObject());
                }
            }
            default -> sendError(exchange, 404, "not_found");
        }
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
        state.register(requested);
        long expiration = Instant.now().plus(365, ChronoUnit.DAYS).toEpochMilli();
        sendOk(exchange, new JSONObject()
                .put("domain_name", requested)
                .put("expiration_date", expiration));
    }

    private void orders(HttpExchange exchange, String method, String[] parts) throws IOException {
        if (!method.equals("GET")) {
            sendOk(exchange, new JSONObject());
            return;
        }
        if (parts.length >= 4) {
            String id = parts[3];
            List<JSONObject> matching = state.orders.stream()
                    .filter(order -> id.equals(order.optString("order_id")))
                    .toList();
            sendOk(exchange, new JSONObject().put("order_list", new JSONArray(matching)));
            return;
        }
        sendOk(exchange, new JSONObject().put("order_list", new JSONArray(state.orders)));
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

    private static void sendError(HttpExchange exchange, int status, String message) throws IOException {
        sendJson(exchange, status, new JSONObject()
                .put("code", String.valueOf(status))
                .put("message", message)
                .put("error", new JSONObject().put("message", message)));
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

    // ------------------------------------------------------------------ //
    // Estado em memória
    // ------------------------------------------------------------------ //

    private static final class State {
        private final Set<String> taken = ConcurrentHashMap.newKeySet();
        private final Set<String> registered = ConcurrentHashMap.newKeySet();
        private final Map<String, List<String>> nameservers = new ConcurrentHashMap<>();
        private final List<JSONObject> orders = new CopyOnWriteArrayList<>();
        private final Map<Integer, JSONObject> contacts = new ConcurrentHashMap<>();
        private final Map<Integer, JSONObject> watchlist = new ConcurrentHashMap<>();
        private final AtomicInteger orderSeq = new AtomicInteger(1000);
        private final AtomicInteger contactSeq = new AtomicInteger(1);
        private final AtomicInteger watchSeq = new AtomicInteger(0);

        private State() {
            taken.addAll(DEFAULT_TAKEN);
        }

        private boolean known(String domain) {
            return taken.contains(domain) || registered.contains(domain);
        }

        private void register(String domain) {
            registered.add(domain);
            JSONObject order = new JSONObject()
                    .put("order_id", String.valueOf(orderSeq.incrementAndGet()))
                    .put("submitted_date", Instant.now().toEpochMilli())
                    .put("currency", "USD")
                    .put("total_cost", "$12.99")
                    .put("total_paid", "$12.99")
                    .put("payment_method", "Account Balance")
                    .put("status", "completed")
                    .put("order_item_list", new JSONArray().put(new JSONObject()
                            .put("type", "domain")
                            .put("name", domain)
                            .put("duration", "1 year")
                            .put("cost", "$12.99")
                            .put("status", "completed")));
            orders.add(order);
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

