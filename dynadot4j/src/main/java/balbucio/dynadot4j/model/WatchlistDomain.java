package balbucio.dynadot4j.model;

import com.google.gson.annotations.SerializedName;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.util.ArrayList;
import java.util.List;

/**
 * Item da watchlist da Dynadot, retornado por {@code list_watchlist_domain}
 * ({@code GET /restful/v2/watchlist/domains}) e {@code get_watchlist_domain}
 * ({@code GET /restful/v2/watchlist/domains/{watch_id}}).
 *
 * <p>Valores documentados de {@code watch_domain_type}: {@code marketplace},
 * {@code auction}, {@code backorder}, {@code closeout}, {@code not_for_sell},
 * {@code available} e {@code all}.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class WatchlistDomain {

    @SerializedName("watch_id")
    private Integer watchId;
    @SerializedName("domain_name")
    private String domainName;
    @SerializedName("domain_name_utf")
    private String domainNameUtf;
    @SerializedName("watch_domain_type")
    private String watchDomainType;
    private String price;
    private String valuation;
    @SerializedName("price_alert")
    private String priceAlert;
    private String registrar;
    private String age;
    @SerializedName("tld_count")
    private String tldCount;
    @SerializedName("nameserver_list")
    private List<String> nameserverList;
    private String status;
    private String note;
    @SerializedName("expiration_date")
    private Long expirationDate;
    @SerializedName("last_updated")
    private Long lastUpdated;
    @SerializedName("auction_time_left")
    private Long auctionTimeLeft;
    @SerializedName("auction_type")
    private String auctionType;
    @SerializedName("bid_count")
    private Integer bidCount;
    @SerializedName("in_drop")
    private Boolean inDrop;

    public List<String> getNameservers() {
        return nameserverList != null ? nameserverList : new ArrayList<>();
    }
}
