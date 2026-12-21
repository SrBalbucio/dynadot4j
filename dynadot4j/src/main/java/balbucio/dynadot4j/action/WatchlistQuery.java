package balbucio.dynadot4j.action;

import lombok.Getter;
import lombok.ToString;

import java.util.ArrayList;
import java.util.List;

/**
 * Filtros opcionais de {@code list_watchlist_domain}
 * ({@code GET /restful/v2/watchlist/domains}).
 *
 * <p>Os campos só são enviados quando preenchidos. {@code expirationStartDate} e
 * {@code expirationEndDate} precisam ser informados juntos (em milissegundos) e o
 * início deve ser menor que o fim.
 */
@Getter
@ToString
public class WatchlistQuery {

    private String registrar;
    private String nameserver;
    private String tld;
    private String watchDomainType;
    private String keyWord;
    private Long expirationStartDate;
    private Long expirationEndDate;
    private Integer pageSize;
    private Integer page;

    public static WatchlistQuery create() {
        return new WatchlistQuery();
    }

    public WatchlistQuery withRegistrar(String registrar) {
        this.registrar = registrar;
        return this;
    }

    public WatchlistQuery withNameserver(String nameserver) {
        this.nameserver = nameserver;
        return this;
    }

    public WatchlistQuery withTld(String tld) {
        this.tld = tld;
        return this;
    }

    public WatchlistQuery withWatchDomainType(String watchDomainType) {
        this.watchDomainType = watchDomainType;
        return this;
    }

    public WatchlistQuery withKeyWord(String keyWord) {
        this.keyWord = keyWord;
        return this;
    }

    public WatchlistQuery withExpirationStartDate(Long expirationStartDate) {
        this.expirationStartDate = expirationStartDate;
        return this;
    }

    public WatchlistQuery withExpirationEndDate(Long expirationEndDate) {
        this.expirationEndDate = expirationEndDate;
        return this;
    }

    public WatchlistQuery withPageSize(Integer pageSize) {
        this.pageSize = pageSize;
        return this;
    }

    public WatchlistQuery withPage(Integer page) {
        this.page = page;
        return this;
    }

    public List<String> toQueryParams() {
        if ((expirationStartDate == null) != (expirationEndDate == null)) {
            throw new IllegalArgumentException(
                    "expiration_start_date and expiration_end_date must be provided together.");
        }
        if (expirationStartDate != null && expirationStartDate > expirationEndDate) {
            throw new IllegalArgumentException(
                    "expiration_start_date must be less than or equal to expiration_end_date.");
        }

        List<String> params = new ArrayList<>();
        if (registrar != null && !registrar.isBlank()) params.add("registrar=" + registrar);
        if (nameserver != null && !nameserver.isBlank()) params.add("nameserver=" + nameserver);
        if (tld != null && !tld.isBlank()) params.add("tld=" + tld);
        if (watchDomainType != null && !watchDomainType.isBlank()) {
            params.add("watch_domain_type=" + watchDomainType);
        }
        if (keyWord != null && !keyWord.isBlank()) params.add("key_word=" + keyWord);
        if (expirationStartDate != null) params.add("expiration_start_date=" + expirationStartDate);
        if (expirationEndDate != null) params.add("expiration_end_date=" + expirationEndDate);
        if (pageSize != null) params.add("page_size=" + pageSize);
        if (page != null) params.add("page=" + page);
        return params;
    }
}
