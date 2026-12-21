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
 * Resposta de {@code add_watchlist_domain}
 * ({@code POST /restful/v2/watchlist/domains}).
 */
@Getter
@Setter
@AllArgsConstructor
@NoArgsConstructor
@ToString
public class WatchlistAddResult {

    @SerializedName("watch_id_list")
    private List<Integer> watchIdList;

    @SerializedName("existing_domain_name_list")
    private List<String> existingDomainNameList;

    public List<Integer> getWatchIds() {
        return watchIdList != null ? watchIdList : new ArrayList<>();
    }

    public List<String> getExistingDomainNames() {
        return existingDomainNameList != null ? existingDomainNameList : new ArrayList<>();
    }
}
