package balbucio.dynadot4j.model;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TransferStatusTest {

    private final Gson gson = new Gson();

    @Test
    void shouldParseTheDocumentedListIncludingFailedReason() {
        TransferStatusResponse response = gson.fromJson("""
                {"domain_transfer_status_list":[
                  {"order_id":"234","transfer_status":"Transferred","failed_reason":"",
                   "expiration_date":1767225600000,"order_created_date":1767139200000,"order_completed_date":1767225600000},
                  {"order_id":"235","transfer_status":"Failed","failed_reason":"Auth code is invalid",
                   "expiration_date":0,"order_created_date":1767139200000,"order_completed_date":1767139260000}
                ]}
                """, TransferStatusResponse.class);

        assertEquals(2, response.getTransferList().size());
        assertEquals("Transferred", response.getTransferList().get(0).getTransferStatus());
        assertEquals("", response.getTransferList().get(0).getFailedReason());
        assertEquals("Failed", response.getTransferList().get(1).getTransferStatus());
        assertEquals("Auth code is invalid", response.getTransferList().get(1).getFailedReason());
        assertEquals(0L, response.getTransferList().get(1).getExpirationDate());
    }

    @Test
    void shouldKeepTheLegacyListKey() {
        TransferStatusResponse response = gson.fromJson("""
                {"transfer_list":[{"order_id":"1","transfer_status":"waiting"}]}
                """, TransferStatusResponse.class);

        assertEquals(1, response.getTransferList().size());
        assertNull(response.getTransferList().get(0).getFailedReason());
    }
}
