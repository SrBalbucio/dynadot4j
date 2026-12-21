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
 * Resposta de {@code list_watchlist_domain}
 * ({@code GET /restful/v2/watchlist/domains}).
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class WatchlistListResponse {

    @SerializedName("watch_domain_list")
    private List<WatchlistDomain> watchDomainList;

    @SerializedName("total")
    private Integer total;

    public List<WatchlistDomain> getItems() {
        return watchDomainList != null ? watchDomainList : new ArrayList<>();
    }
}
