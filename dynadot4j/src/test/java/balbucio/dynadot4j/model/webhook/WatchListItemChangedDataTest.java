package balbucio.dynadot4j.model.webhook;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class WatchListItemChangedDataTest {

    private final Gson gson = new Gson();

    @Test
    void shouldMapEveryWatchListBlock() {
        WatchListItemChangedData data = gson.fromJson("""
                {
                  "type_name":"available",
                  "available":{"domain_name":"a.com","is_available":true},
                  "registered":{"domain_name":"b.com","is_registered":true},
                  "auction":{"domain_name":"c.com","is_auction":true},
                  "marketplace":{"domain_name":"d.com","is_marketplace":true},
                  "closeout":{"domain_name":"e.com","is_closeout":true},
                  "drop":{"domain_name":"f.com","is_drop":true},
                  "removed":{"domain_name":"g.com","is_removed":true},
                  "price_change":{"account_name":"user","domain_name":"h.com","old_price":"1","new_price":"2"},
                  "auction_end_time":{"domain_name":"i.com","is_watch_auction_time_end":true,"auction_time_left":"1h","auction_time_left_title":"1 hour"},
                  "name_server_change":{"account_name":"user","domain_name":"j.com","old_name_servers":"ns1","new_name_servers":"ns2"}
                }
                """, WatchListItemChangedData.class);

        assertEquals("available", data.getTypeName());
        assertTrue(data.getAvailable().getIsAvailable());
        assertTrue(data.getRegistered().getIsRegistered());
        assertTrue(data.getAuction().getIsAuction());
        assertTrue(data.getMarketplace().getIsMarketplace());
        assertTrue(data.getCloseout().getIsCloseout());
        assertTrue(data.getDrop().getIsDrop());
        assertTrue(data.getRemoved().getIsRemoved());
        assertEquals("h.com", data.getPriceChange().getDomainName());
        assertTrue(data.getAuctionEndTime().getIsWatchAuctionEnd());
        assertEquals("ns2", data.getNameServerChange().getNewNameServers());
    }
}
