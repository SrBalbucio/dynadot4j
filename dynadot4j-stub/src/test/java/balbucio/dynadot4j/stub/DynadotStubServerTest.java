package balbucio.dynadot4j.stub;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DynadotStubServerTest {

    @Test
    void bulkSearchShouldReportAvailabilityAndPrices() throws Exception {
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            HttpResponse<String> response = get(server,
                    "/restful/v2/domains/bulk_search?domain_name_list=stub-test.com,taken.com&currency=USD&show_price=true");
            assertEquals(200, response.statusCode());

            JSONObject body = new JSONObject(response.body());
            assertEquals("200", body.getString("code"));
            JSONArray results = body.getJSONObject("data").getJSONArray("domain_result_list");
            assertEquals(2, results.length());
            assertEquals("Yes", results.getJSONObject(0).getString("available"));
            assertEquals("no", results.getJSONObject(1).getString("available"));
            assertEquals("0/1 year", results.getJSONObject(0)
                    .getJSONArray("price_list").getJSONObject(0).getString("unit"));
            assertFalse(results.getJSONObject(0).has("source"));
            assertFalse(results.getJSONObject(0).has("confidence"));
        }
    }

    @Test
    void tldPriceShouldPaginateWithAnEmptySecondPage() throws Exception {
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            JSONObject first = new JSONObject(get(server,
                    "/restful/v2/domains/get_tld_price?currency=USD&page=1&page_size=100").body());
            assertTrue(first.getJSONObject("data").getJSONArray("tld_price_list").length() > 0);

            JSONObject second = new JSONObject(get(server,
                    "/restful/v2/domains/get_tld_price?currency=USD&page=2&page_size=100").body());
            assertEquals(0, second.getJSONObject("data").getJSONArray("tld_price_list").length());
        }
    }

    @Test
    void unknownRouteShouldReturnDynadotShapedError() throws Exception {
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            HttpResponse<String> response = get(server, "/restful/v2/nope");
            assertEquals(404, response.statusCode());
            JSONObject body = new JSONObject(response.body());
            assertEquals("404", body.getString("code"));
            assertTrue(body.has("error"));
        }
    }

    private static HttpResponse<String> get(DynadotStubServer server, String path) throws Exception {
        return HttpClient.newHttpClient().send(
                HttpRequest.newBuilder(URI.create(server.baseUrl() + path)).GET().build(),
                HttpResponse.BodyHandlers.ofString());
    }
}
