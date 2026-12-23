package balbucio.dynadot4j.client;

import balbucio.dynadot4j.Dynadot;
import balbucio.dynadot4j.DynadotConfig;
import balbucio.dynadot4j.DynadotRequester;
import balbucio.dynadot4j.model.AccountPriceLevel;
import balbucio.dynadot4j.model.DynadotHttpResponse;
import com.google.gson.Gson;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Captor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderClientTest {

    @Mock
    private Dynadot dynadot;

    @Mock
    private DynadotRequester requester;

    @Captor
    private ArgumentCaptor<String> pathCaptor;

    @Captor
    private ArgumentCaptor<String> bodyCaptor;

    private Gson gson;
    private OrderClient client;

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

        client = new OrderClient(dynadot);
    }

    @Test
    void cancelTransferShouldPostCorrectPath() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{}}
                """, DynadotHttpResponse.class);
        when(requester.post(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        client.cancelTransfer("order123", "example.com").get();

        verify(requester).post(eq("restful/v2/orders/order123/cancel_transfer"), bodyCaptor.capture());
        assertTrue(bodyCaptor.getValue().contains("\"domain_name\":\"example.com\""));
    }

    @Test
    void cancelTransferShouldPropagateError() {
        when(requester.post(anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("API error")));

        assertThrows(Exception.class, () -> client.cancelTransfer("order123", "example.com").get());
    }

    @Test
    void setTransferAuthCodeShouldPostCorrectPathAndBody() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{}}
                """, DynadotHttpResponse.class);
        when(requester.post(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        client.setTransferAuthCode("order123", "example.com", "newauthcode").get();

        verify(requester).post(eq("restful/v2/orders/order123/update_transfer_auth_code"), bodyCaptor.capture());
        assertTrue(bodyCaptor.getValue().contains("\"auth_code\":\"newauthcode\""));
    }

    @Test
    void setTransferAuthCodeShouldPropagateError() {
        when(requester.post(anyString(), anyString()))
                .thenReturn(CompletableFuture.failedFuture(new RuntimeException("API error")));

        assertThrows(Exception.class, () -> client.setTransferAuthCode("order123", "example.com", "code").get());
    }

    @Test
    void getOrderStatusShouldGetCorrectPath() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"order_list":[{"order_id":123,"submitted_date":1000,"currency":"USD","status":"Completed"}]}}
                """, DynadotHttpResponse.class);
        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var order = client.getOrderStatus("order123").get();

        verify(requester).get(eq("restful/v2/orders/order123"));
        assertNotNull(order);
        assertEquals(123, order.getOrderId());
    }

    @Test
    void getOrderStatusShouldParseTheDocumentedSingleOrderShape() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"order_id":1001,"order_status":"Under Investigation",
                "order_status_item_list":[{"type":"Domain Registration","name":"example.com","duration":1,"cost":"$12.99","status":"Under Investigation"}]}}
                """, DynadotHttpResponse.class);
        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var order = client.getOrderStatus("1001").get();

        assertNotNull(order);
        assertEquals(1001, order.getOrderId());
        assertEquals("Under Investigation", order.getStatus());
        assertEquals(1, order.getOrderItems().size());
        assertEquals("example.com", order.getOrderItems().get(0).getName());
        assertEquals("1", order.getOrderItems().get(0).getDuration());
    }

    @Test
    void getOrderStatusShouldReturnNullWhenTheResponseHasNoOrder() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"code":"200","message":"Success"}
                """, DynadotHttpResponse.class);
        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        assertNull(client.getOrderStatus("999").get());
    }

    @Test
    void getOrderHistoryShouldGetCorrectPath() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"order_list":[{"order_id":456,"submitted_date":2000,"currency":"USD","status":"Completed"}]}}
                """, DynadotHttpResponse.class);
        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var orders = client.getOrderHistory(1, 10).get();

        verify(requester).get(eq("restful/v2/orders?page=1&page_size=10"));
        assertEquals(1, orders.size());
        assertEquals(456, orders.get(0).getOrderId());
    }
}
