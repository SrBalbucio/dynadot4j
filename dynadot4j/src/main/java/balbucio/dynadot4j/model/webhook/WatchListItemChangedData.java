package balbucio.dynadot4j.model.webhook;

import com.google.gson.annotations.SerializedName;
import lombok.Getter;
import lombok.ToString;

/**
 * Dados do webhook {@code watch_list_item_changed}.
 *
 * <p>O evento traz {@code type_name} e o bloco correspondente ao tipo de mudança
 * monitorada na watchlist ({@code available}, {@code registered}, {@code auction},
 * {@code marketplace}, {@code closeout}, {@code drop}, {@code removed},
 * {@code price_change}, {@code auction_end_time} ou {@code name_server_change}).
 * Os nomes {@code auction_end_time} e {@code name_server_change} também são aceitos
 * nas grafias usadas nos parâmetros do contrato ({@code auction_endtime} e
 * {@code ns_change}).
 */
@Getter
@ToString
public class WatchListItemChangedData {

    @SerializedName("type_name")
    private String typeName;
    private String type;
    private AvailableData available;
    private RegisteredData registered;
    private AuctionData auction;
    private MarketplaceData marketplace;
    private CloseoutData closeout;
    private DropData drop;
    private RemovedData removed;
    @SerializedName("price_change")
    private PriceChangeData priceChange;
    @SerializedName(value = "auction_end_time", alternate = {"auction_endtime"})
    private AuctionEndTimeData auctionEndTime;
    @SerializedName(value = "name_server_change", alternate = {"ns_change"})
    private NameServerChangeData nameServerChange;

    @Getter
    @ToString
    public static class AvailableData {
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("is_available")
        private Boolean isAvailable;
    }

    @Getter
    @ToString
    public static class RegisteredData {
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("is_registered")
        private Boolean isRegistered;
    }

    @Getter
    @ToString
    public static class AuctionData {
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("is_auction")
        private Boolean isAuction;
    }

    @Getter
    @ToString
    public static class MarketplaceData {
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("is_marketplace")
        private Boolean isMarketplace;
    }

    @Getter
    @ToString
    public static class CloseoutData {
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("is_closeout")
        private Boolean isCloseout;
    }

    @Getter
    @ToString
    public static class DropData {
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("is_drop")
        private Boolean isDrop;
    }

    @Getter
    @ToString
    public static class RemovedData {
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("is_removed")
        private Boolean isRemoved;
    }

    @Getter
    @ToString
    public static class PriceChangeData {
        @SerializedName("account_name")
        private String accountName;
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("old_price")
        private String oldPrice;
        @SerializedName("new_price")
        private String newPrice;
    }

    @Getter
    @ToString
    public static class AuctionEndTimeData {
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName(value = "is_watch_auction_time_end", alternate = {"is_watch_auction_end"})
        private Boolean isWatchAuctionEnd;
        @SerializedName("auction_time_left")
        private String auctionTimeLeft;
        @SerializedName("auction_time_left_title")
        private String auctionTimeLeftTitle;
    }

    @Getter
    @ToString
    public static class NameServerChangeData {
        @SerializedName("account_name")
        private String accountName;
        @SerializedName("domain_name")
        private String domainName;
        @SerializedName("old_name_servers")
        private String oldNameServers;
        @SerializedName("new_name_servers")
        private String newNameServers;
    }
}
