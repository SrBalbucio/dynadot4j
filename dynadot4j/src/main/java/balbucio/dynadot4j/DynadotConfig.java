package balbucio.dynadot4j;

import balbucio.dynadot4j.model.AccountPriceLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.Setter;

import java.util.concurrent.ScheduledExecutorService;

@Getter
@Setter
@Builder
public class DynadotConfig {

    public static final int DEFAULT_REQUEST_TIMEOUT_MILLIS = 30_000;

    private String apiKey;
    private String apiSecret;
    private String endpointUrl;
    private AccountPriceLevel priceLevel;
    private ScheduledExecutorService executorService;
    @Builder.Default
    private int requestThreads = 0;
    /**
     * Timeout HTTP (conexão/leitura) por requisição. O SDK não aplica timeout
     * de transporte além do default do Jsoup; o chamador pode reduzir isso
     * para liberar a conta do registrador mais cedo.
     */
    @Builder.Default
    private int requestTimeoutMillis = DEFAULT_REQUEST_TIMEOUT_MILLIS;
    private boolean debug;

}
