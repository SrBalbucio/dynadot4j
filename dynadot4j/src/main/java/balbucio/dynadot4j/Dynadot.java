package balbucio.dynadot4j;

import balbucio.dynadot4j.client.AccountClient;
import balbucio.dynadot4j.client.AftermarketClient;
import balbucio.dynadot4j.client.ContactClient;
import balbucio.dynadot4j.client.DomainClient;
import balbucio.dynadot4j.client.OrderClient;
import balbucio.dynadot4j.client.WatchlistClient;
import balbucio.dynadot4j.model.AccountPriceLevel;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import lombok.Getter;

import java.security.NoSuchAlgorithmException;
import java.util.concurrent.Executors;

@Getter
public class Dynadot implements AutoCloseable {

    private final DynadotConfig config;
    private final DynadotRequester requester;
    private final Gson gson;

    private final DomainClient domainClient;
    private final ContactClient contactClient;
    private final AccountClient accountClient;
    private final OrderClient orderClient;
    private final AftermarketClient aftermarketClient;
    private final WatchlistClient watchlistClient;

    public Dynadot(DynadotConfig config) throws NoSuchAlgorithmException {
        this.config = config;

        if(config.getApiKey() == null || config.getApiSecret() == null)
            throw new NullPointerException("The credentials were not entered correctly.");

        this.requester = new DynadotRequester(this, config);
        this.gson = new GsonBuilder()
                .enableComplexMapKeySerialization()
                .serializeNulls()
                .create();

        this.domainClient = new DomainClient(this);
        this.contactClient = new ContactClient(this);
        this.accountClient = new AccountClient(this);
        this.orderClient = new OrderClient(this);
        this.aftermarketClient = new AftermarketClient(this);
        this.watchlistClient = new WatchlistClient(this);
    }

    public static DynadotConfig.DynadotConfigBuilder createDefault() {
        return DynadotConfig.builder()
                .debug(false)
                .priceLevel(AccountPriceLevel.REGULAR)
                .executorService(Executors.newSingleThreadScheduledExecutor())
                .endpointUrl("https://api.dynadot.com")
                .requestThreads(0)
                .requestTimeoutMillis(DynadotConfig.DEFAULT_REQUEST_TIMEOUT_MILLIS);
    }

    /**
     * Encerra o dispatcher de requisições deste cliente. O executor externo
     * (quando compartilhado) não é desligado; apenas as tarefas agendadas
     * deste cliente são canceladas.
     */
    @Override
    public void close() {
        if (requester != null) {
            requester.close();
        }
    }
}
