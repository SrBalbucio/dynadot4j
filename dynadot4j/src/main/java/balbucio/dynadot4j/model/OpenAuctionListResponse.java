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
 * Envelope de {@code get_open_auctions}
 * ({@code GET /restful/v2/aftermarket/auctions/open}).
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class OpenAuctionListResponse {

    @SerializedName("auction_detail_info_list")
    private List<AuctionDetailInfo> auctionDetailInfoList;

    public List<AuctionDetailInfo> getItems() {
        return auctionDetailInfoList != null ? auctionDetailInfoList : new ArrayList<>();
    }
}
