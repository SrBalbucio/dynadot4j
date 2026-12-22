package balbucio.dynadot4j;

import balbucio.dynadot4j.exception.DomainRequiresInvestigationException;
import balbucio.dynadot4j.exception.DynadotHttpException;
import balbucio.dynadot4j.exception.DynadotTooManyRequestException;
import balbucio.dynadot4j.model.AccountPriceLevel;
import balbucio.dynadot4j.model.DynadotHttpResponse;
import lombok.Getter;
import org.json.JSONObject;
import org.jsoup.Connection;
import org.jsoup.Jsoup;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Executa requisições HTTP do SDK com fila thread-safe e rate limiting.
 *
 * <p>A implementação anterior criava {@code maxRequestPerSec + requestThreads}
 * tarefas agendadas para cada cliente (600 no tier Super Bulk), todas fazendo
 * poll de uma {@link java.util.LinkedList} e compartilhando o mesmo {@link Mac}.
 * Agora existe um único dispatcher por cliente, fila concorrente, assinatura
 * com {@code Mac} local e um token bucket simples por nível de conta.</p>
 */
@Getter
public class DynadotRequester implements Runnable {

    private static final long MAX_DISPATCH_INTERVAL_MILLIS = 25;

    private final DynadotConfig config;
    private final Dynadot instance;
    private final ScheduledExecutorService executor;
    private final ConcurrentLinkedQueue<PendingRequest> queue = new ConcurrentLinkedQueue<>();
    private final SecretKeySpec key;
    private final AtomicInteger inFlight = new AtomicInteger();
    private final ScheduledFuture<?> dispatchFuture;

    private final int maxConcurrent;
    private final double permitsPerSecond;

    // Campos acessados somente pelo dispatcher (tarefa única agendada).
    private double availableTokens = 1.0;
    private long lastRefillNanos = System.nanoTime();
    private volatile boolean closed;

    public DynadotRequester(Dynadot instance, DynadotConfig config) throws NoSuchAlgorithmException {
        this.instance = instance;
        this.config = config;
        this.executor = config.getExecutorService();

        if (!config.getEndpointUrl().endsWith("/")) {
            config.setEndpointUrl(config.getEndpointUrl() + "/");
        }

        this.key = new SecretKeySpec(config.getApiSecret().trim().getBytes(StandardCharsets.UTF_8), "HmacSHA256");

        AccountPriceLevel priceLevel = config.getPriceLevel() != null ? config.getPriceLevel() : AccountPriceLevel.REGULAR;
        this.permitsPerSecond = Math.max(1, priceLevel.getMaxRequestPerSec());
        this.maxConcurrent = Math.max(1, config.getRequestThreads());

        long dispatchInterval = permitsPerSecond >= 100 ? 2 : permitsPerSecond >= 10 ? 5 : MAX_DISPATCH_INTERVAL_MILLIS;
        this.dispatchFuture = executor.scheduleWithFixedDelay(
                this::dispatch, 0, dispatchInterval, TimeUnit.MILLISECONDS);
    }

    private String getPath(String path) {
        if (path.startsWith("/")) {
            path = path.substring(1);
        }

        return this.config.getEndpointUrl() + path;
    }

    private String getSignaturePath(String path) {
        String parsedPath = path == null ? "" : path.trim();
        if (!parsedPath.startsWith("/")) {
            parsedPath = "/" + parsedPath;
        }
        return parsedPath;
    }

    private String generateSignature(String path, UUID requestId, String body) {
        String stringToSign = config.getApiKey().trim() + "\n"
                + getSignaturePath(path) + "\n"
                + (requestId != null ? requestId : "") + "\n"
                + (body != null ? body : "");

        try {
            // Mac não é thread-safe: cada requisição usa a própria instância.
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(key);
            byte[] hash = mac.doFinal(stringToSign.getBytes(StandardCharsets.UTF_8));
            return Base64.getEncoder().encodeToString(hash);
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate X-Signature.", ex);
        }
    }

    public Connection getConnection(String path, Connection.Method method, UUID requestId, String body) {
        String signature = generateSignature(path, requestId, body);
        int timeoutMillis = config.getRequestTimeoutMillis() > 0
                ? config.getRequestTimeoutMillis()
                : DynadotConfig.DEFAULT_REQUEST_TIMEOUT_MILLIS;

        Connection connection = Jsoup.connect(getPath(path))
                .method(method)
                .timeout(timeoutMillis)
                .header("Accept", "application/json")
                .header("Authorization", "Bearer " + this.config.getApiKey().trim())
                .header("X-Signature", signature)
                .ignoreContentType(true)
                .ignoreHttpErrors(true)
                .followRedirects(true);

        if (body != null) {
            connection.header("Content-Type", "application/json");
            connection.requestBody(body);
        }

        if (requestId != null) {
            connection.header("X-Request-ID", requestId.toString());
        }

        return connection;
    }

    public CompletableFuture<DynadotHttpResponse> getResponse(String path, Connection.Method method, UUID requestId, String body) {
        CompletableFuture<DynadotHttpResponse> future = new CompletableFuture<>();
        if (closed) {
            future.completeExceptionally(new CancellationException("Dynadot requester is closed."));
            return future;
        }

        queue.offer(new PendingRequest(path, method, requestId, body, future));
        return future;
    }

    private void execute(PendingRequest pending) {
        if (pending.future().isDone()) return;

        try {
            Connection connection = getConnection(pending.path(), pending.method(), pending.requestId(), pending.body());
            Connection.Response response = connection.execute();
            String raw = response.body();
            throwFailMessage(response, raw);
            if (!pending.future().isDone()) {
                pending.future().complete(this.instance.getGson().fromJson(raw, DynadotHttpResponse.class));
            }
        } catch (Exception ex) {
            if (!pending.future().isDone()) {
                pending.future().completeExceptionally(ex);
            }
        }
    }

    private void refillTokens() {
        long now = System.nanoTime();
        long elapsed = now - lastRefillNanos;
        if (elapsed <= 0) return;

        availableTokens = Math.min(1.0, availableTokens + (elapsed / 1_000_000_000.0) * permitsPerSecond);
        lastRefillNanos = now;
    }

    private void dispatch() {
        if (closed) return;

        refillTokens();
        while (!closed && inFlight.get() < maxConcurrent && availableTokens >= 1.0) {
            PendingRequest pending = queue.poll();
            if (pending == null) break;
            if (pending.future().isDone()) continue;

            availableTokens -= 1.0;
            inFlight.incrementAndGet();
            try {
                executor.execute(() -> {
                    try {
                        execute(pending);
                    } finally {
                        inFlight.decrementAndGet();
                    }
                });
            } catch (RejectedExecutionException ex) {
                inFlight.decrementAndGet();
                availableTokens = Math.min(1.0, availableTokens + 1.0);
                pending.future().completeExceptionally(ex);
                break;
            }
        }
    }

    /**
     * Encerra o dispatcher e falha requisições ainda na fila. Não desliga o
     * {@link ScheduledExecutorService}, pois ele pode ser compartilhado entre
     * vários clientes (ex.: pool de contas do provider).
     */
    public void close() {
        closed = true;
        if (dispatchFuture != null) {
            dispatchFuture.cancel(false);
        }

        PendingRequest pending;
        while ((pending = queue.poll()) != null) {
            pending.future().completeExceptionally(new CancellationException("Dynadot requester is closed."));
        }
    }

    public CompletableFuture<DynadotHttpResponse> post(String path, UUID requestId, String body) {
        return getResponse(path, Connection.Method.POST, requestId, body);
    }

    public CompletableFuture<DynadotHttpResponse> post(String path, String body) {
        return getResponse(path, Connection.Method.POST, UUID.randomUUID(), body);
    }

    public CompletableFuture<DynadotHttpResponse> put(String path, UUID requestId, String body) {
        return getResponse(path, Connection.Method.PUT, requestId, body);
    }

    public CompletableFuture<DynadotHttpResponse> put(String path, String body) {
        return getResponse(path, Connection.Method.PUT, UUID.randomUUID(), body);
    }

    public CompletableFuture<DynadotHttpResponse> del(String path, UUID requestId) {
        return getResponse(path, Connection.Method.DELETE, requestId, null);
    }

    public CompletableFuture<DynadotHttpResponse> del(String path, UUID requestId, String body) {
        return getResponse(path, Connection.Method.DELETE, requestId, body);
    }

    public CompletableFuture<DynadotHttpResponse> del(String path) {
        return getResponse(path, Connection.Method.DELETE, UUID.randomUUID(), null);
    }

    public CompletableFuture<DynadotHttpResponse> del(String path, String body) {
        return getResponse(path, Connection.Method.DELETE, UUID.randomUUID(), body);
    }

    public CompletableFuture<DynadotHttpResponse> get(String path, UUID requestId) {
        return getResponse(path, Connection.Method.GET, requestId, null);
    }

    public CompletableFuture<DynadotHttpResponse> get(String path) {
        return getResponse(path, Connection.Method.GET, UUID.randomUUID(), null);
    }

    public void throwFailMessage(Connection.Response response, String bodyRaw) {
        JSONObject body = new JSONObject(bodyRaw);

        if (config.isDebug()) System.out.println(body.toString());

        int statusCode = body.optInt("code", response.statusCode());

        if (statusCode == 200 || statusCode == 201 || statusCode == 202) return;

        JSONObject error = body.optJSONObject("error");

        if (statusCode == 500 && error != null && DomainRequiresInvestigationException.matches(error)) {
            throw new DomainRequiresInvestigationException(response, error, statusCode);
        }

        if (error == null) {
            error = new JSONObject().put("description",
                    body.optString("message", "The Dynadot API returned an error."));
        }

        switch (response.statusCode()) {
            case 429 -> throw new DynadotTooManyRequestException(response, error, statusCode);
            default -> throw new DynadotHttpException(response, error, statusCode);
        }
    }

    @Override
    public void run() {
        dispatch();
    }

    private record PendingRequest(
            String path,
            Connection.Method method,
            UUID requestId,
            String body,
            CompletableFuture<DynadotHttpResponse> future
    ) {
    }
}
