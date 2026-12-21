package balbucio.dynadot4j.client;

import balbucio.dynadot4j.Dynadot;
import balbucio.dynadot4j.DynadotConfig;
import balbucio.dynadot4j.DynadotRequester;
import balbucio.dynadot4j.action.WatchlistQuery;
import balbucio.dynadot4j.model.AccountPriceLevel;
import balbucio.dynadot4j.model.DynadotHttpResponse;
import com.google.gson.Gson;
import org.json.JSONObject;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class WatchlistClientTest {

    @Mock
    private Dynadot dynadot;

    @Mock
    private DynadotRequester requester;

    @Captor
    private ArgumentCaptor<String> pathCaptor;

    @Captor
    private ArgumentCaptor<String> bodyCaptor;

    private Gson gson;
    private WatchlistClient client;

    @BeforeEach
    void setUp() {
        gson = new Gson();
        DynadotConfig config = Dynadot.createDefault()
                .apiKey("key")
                .apiSecret("secret")
                .priceLevel(AccountPriceLevel.REGULAR)
                .build();

        lenient().when(dynadot.getConfig()).thenReturn(config);
        lenient().when(dynadot.getRequester()).thenReturn(requester);
        lenient().when(dynadot.getGson()).thenReturn(gson);

        client = new WatchlistClient(dynadot);
    }

    @Test
    void addDomainsShouldPostListAndParseResult() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"watch_id_list":[1,2],"existing_domain_name_list":["existing.com"]}}
                """, DynadotHttpResponse.class);
        when(requester.post(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var result = client.addDomains(List.of("new.com", "other.net")).get();

        verify(requester).post(eq("restful/v2/watchlist/domains"), bodyCaptor.capture());
        JSONObject body = new JSONObject(bodyCaptor.getValue());
        assertEquals(2, body.getJSONArray("domain_name_list").length());
        assertEquals("new.com", body.getJSONArray("domain_name_list").getString(0));
        assertEquals(List.of(1, 2), result.getWatchIds());
        assertEquals(List.of("existing.com"), result.getExistingDomainNames());
    }

    @Test
    void addDomainsShouldValidateListSize() {
        assertThrows(IllegalArgumentException.class, () -> client.addDomains(List.of()));
        assertThrows(IllegalArgumentException.class, () -> client.addDomains(List.of(
                "1.com", "2.com", "3.com", "4.com", "5.com",
                "6.com", "7.com", "8.com", "9.com", "10.com", "11.com")));
        verifyNoInteractions(requester);
    }

    @Test
    void listDomainsWithoutQueryShouldGetBasePath() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"watch_domain_list":[{"watch_id":7,"domain_name":"example.com","nameserver_list":["ns1.example.com"]}],"total":1}}
                """, DynadotHttpResponse.class);
        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var result = client.listDomains().get();

        verify(requester).get("restful/v2/watchlist/domains");
        assertEquals(1, result.getTotal());
        assertEquals(1, result.getItems().size());
        assertEquals(7, result.getItems().get(0).getWatchId());
        assertEquals(List.of("ns1.example.com"), result.getItems().get(0).getNameservers());
    }

    @Test
    void listDomainsShouldSendAllQueryFilters() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"watch_domain_list":[],"total":0}}
                """, DynadotHttpResponse.class);
        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        WatchlistQuery query = WatchlistQuery.create()
                .withRegistrar("Dynadot")
                .withNameserver("ns1.example.com")
                .withTld("com")
                .withWatchDomainType("auction")
                .withKeyWord("example")
                .withExpirationStartDate(1000L)
                .withExpirationEndDate(2000L)
                .withPageSize(25)
                .withPage(2);
        client.listDomains(query).get();

        verify(requester).get(eq(
                "restful/v2/watchlist/domains?registrar=Dynadot&nameserver=ns1.example.com"
                        + "&tld=com&watch_domain_type=auction&key_word=example"
                        + "&expiration_start_date=1000&expiration_end_date=2000"
                        + "&page_size=25&page=2"));
        assertTrue(WatchlistQuery.create().toQueryParams().isEmpty());
    }

    @Test
    void listDomainsShouldRejectHalfOrInvertedExpirationRange() {
        WatchlistQuery startOnly = WatchlistQuery.create().withExpirationStartDate(1000L);
        assertThrows(IllegalArgumentException.class, startOnly::toQueryParams);

        WatchlistQuery inverted = WatchlistQuery.create()
                .withExpirationStartDate(2000L)
                .withExpirationEndDate(1000L);
        assertThrows(IllegalArgumentException.class, inverted::toQueryParams);
        verifyNoInteractions(requester);
    }

    @Test
    void getDomainShouldGetPathAndParseWatchDomain() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"watch_domain":{"watch_id":9,"domain_name":"example.com","watch_domain_type":"auction","in_drop":false}}}
                """, DynadotHttpResponse.class);
        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var domain = client.getDomain(9).get();

        verify(requester).get("restful/v2/watchlist/domains/9");
        assertEquals(9, domain.getWatchId());
        assertEquals("example.com", domain.getDomainName());
        assertEquals("auction", domain.getWatchDomainType());
        assertFalse(domain.getInDrop());
    }

    @Test
    void getDomainShouldReturnNullWhenWatchDomainIsAbsent() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{}}
                """, DynadotHttpResponse.class);
        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        assertNull(client.getDomain(9).get());
    }

    @Test
    void updateDomainShouldPutEmptyBody() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{}}
                """, DynadotHttpResponse.class);
        when(requester.put(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        client.updateDomain(5).get();

        verify(requester).put("restful/v2/watchlist/domains/5", "{}");
    }

    @Test
    void removeDomainShouldDeleteWithConfirmBody() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{}}
                """, DynadotHttpResponse.class);
        when(requester.del(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        client.removeDomain(5, true).get();

        verify(requester).del(eq("restful/v2/watchlist/domains/5"), bodyCaptor.capture());
        JSONObject body = new JSONObject(bodyCaptor.getValue());
        assertTrue(body.getBoolean("confirm_delete_backorder"));
    }

    @Test
    void removeDomainWithoutArgsShouldDefaultConfirmToFalse() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{}}
                """, DynadotHttpResponse.class);
        when(requester.del(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        client.removeDomain(5).get();

        verify(requester).del(eq("restful/v2/watchlist/domains/5"), bodyCaptor.capture());
        assertFalse(new JSONObject(bodyCaptor.getValue()).getBoolean("confirm_delete_backorder"));
    }

    @Test
    void setActiveShouldPutActivePath() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{}}
                """, DynadotHttpResponse.class);
        when(requester.put(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        client.setActive(3).get();

        verify(requester).put("restful/v2/watchlist/domains/3/active", "{}");
    }

    @Test
    void setInactiveShouldPutInactivePathWithConfirmBody() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{}}
                """, DynadotHttpResponse.class);
        when(requester.put(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        client.setInactive(3, true).get();

        verify(requester).put(eq("restful/v2/watchlist/domains/3/inactive"), bodyCaptor.capture());
        assertTrue(new JSONObject(bodyCaptor.getValue()).getBoolean("confirm_delete_backorder"));
    }

    @Test
    void shouldPropagateErrors() {
        when(requester.post(anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("API error")));
        assertThrows(Exception.class, () -> client.addDomains(List.of("example.com")).get());
    }
}
