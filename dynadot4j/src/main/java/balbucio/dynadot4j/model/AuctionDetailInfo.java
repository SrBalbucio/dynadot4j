package balbucio.dynadot4j.model;

import com.google.gson.annotations.SerializedName;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

/**
 * Item de leilão aberto retornado por {@code get_open_auctions}
 * ({@code GET /restful/v2/aftermarket/auctions/open}),
 * dentro do envelope {@code data.auction_detail_info_list}.
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class AuctionDetailInfo {

    @SerializedName("auction_id")
    private Integer auctionId;
    @SerializedName("auction_type")
    private String auctionType;
    private Integer bidders;
    @SerializedName("domain_name_utf")
    private String domainNameUtf;
    @SerializedName("current_price")
    private String currentPrice;
    @SerializedName("renewal_price")
    private String renewalPrice;
    private String currency;
    private Integer bids;
    @SerializedName("end_time_utc")
    private String endTimeUtc;
    @SerializedName("end_time_stamp")
    private Long endTimeStamp;
    @SerializedName("time_left")
    private String timeLeft;
    private String revenue;
    @SerializedName("revenue_currency")
    private String revenueCurrency;
    private Long visitors;
    @SerializedName("inbound_links")
    private Long inboundLinks;
    private Integer age;
    @SerializedName("is_pre_auction")
    private Boolean isPreAuction;
}
