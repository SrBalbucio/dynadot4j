package balbucio.dynadot4j.client;

import balbucio.dynadot4j.Dynadot;
import balbucio.dynadot4j.DynadotConfig;
import balbucio.dynadot4j.DynadotRequester;
import balbucio.dynadot4j.model.DynadotHttpResponse;
import balbucio.dynadot4j.model.RegistrantContact;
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
class ContactClientTest {

    @Mock
    private Dynadot dynadot;

    @Mock
    private DynadotRequester requester;

    @Captor
    private ArgumentCaptor<String> bodyCaptor;

    private Gson gson;
    private ContactClient client;

    @BeforeEach
    void setUp() {
        gson = new Gson();
        DynadotConfig config = Dynadot.createDefault()
                .apiKey("key")
                .apiSecret("secret")
                .build();

        lenient().when(dynadot.getConfig()).thenReturn(config);
        lenient().when(dynadot.getRequester()).thenReturn(requester);
        lenient().when(dynadot.getGson()).thenReturn(gson);

        client = new ContactClient(dynadot);
    }

    @Test
    void createContactShouldReturnContactId() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"contact_id":42}}
                """, DynadotHttpResponse.class);

        when(requester.post(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        RegistrantContact contact = RegistrantContact.builder()
                .name("John").email("j@j.com").build();

        int id = client.createContact(contact).get();
        assertEquals(42, id);
        verify(requester).post(eq("restful/v2/contacts"), bodyCaptor.capture());
        assertTrue(bodyCaptor.getValue().contains("\"contact\""));
    }

    @Test
    void getContactShouldReturnContact() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"contact":{"name":"John","email":"j@j.com","organization":"","phone_number":"","phone_cc":"","address1":"","city":"","state":"","country":""}}}
                """, DynadotHttpResponse.class);

        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        RegistrantContact contact = client.getContact(1).get();

        assertNotNull(contact);
        assertEquals("John", contact.getName());
        assertEquals("j@j.com", contact.getEmail());
        verify(requester).get("restful/v2/contacts/1");
    }

    @Test
    void updateContactShouldReturnContactId() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"contact_id":42}}
                """, DynadotHttpResponse.class);

        when(requester.put(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        RegistrantContact contact = RegistrantContact.builder().name("John").build();
        int id = client.updateContact(1, contact).get();

        assertEquals(42, id);
        verify(requester).put(eq("restful/v2/contacts/1"), bodyCaptor.capture());
        assertTrue(bodyCaptor.getValue().contains("\"contact\""));
    }

    @Test
    void listContactsShouldGetCorrectPathAndParseList() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"contact_list":[{"contact_id":1,"name":"John","email":"j@j.com"}]}}
                """, DynadotHttpResponse.class);

        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var contacts = client.listContacts(1, 10).get();

        assertNotNull(contacts);
        assertEquals(1, contacts.size());
        assertEquals(1, contacts.get(0).getContactId());
        verify(requester).get(eq("restful/v2/contacts?page=1&page_size=10"));
    }

    @Test
    void deleteContactShouldCompleteSuccessfully() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"code":"200","message":"OK","data":{}}
                """, DynadotHttpResponse.class);

        when(requester.del(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        assertDoesNotThrow(() -> client.deleteContact(1).get());
        verify(requester).del("restful/v2/contacts/1");
    }

    @Test
    void deleteContactShouldPropagateError() {
        when(requester.del(anyString())).thenReturn(CompletableFuture.failedFuture(new RuntimeException("API error")));

        assertThrows(Exception.class, () -> client.deleteContact(1).get());
    }

    @Test
    void getKycInfoShouldGetCorrectPathAndParseStatus() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"kyc_status":"NOT_STARTED","kyc_verification_url":""}}
                """, DynadotHttpResponse.class);

        when(requester.get(anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var status = client.getKycInfo(7).get();

        assertNotNull(status);
        assertEquals("NOT_STARTED", status.getKycStatus());
        assertEquals("", status.getKycVerificationUrl());
        verify(requester).get("restful/v2/contacts/7/get_kyc_info");
    }

    @Test
    void createKycRequestShouldPostTypeAndParseStatus() throws Exception {
        DynadotHttpResponse response = gson.fromJson("""
                {"data":{"kyc_status":"ACTION_REQUIRED","kyc_verification_url":"https://example.com/verify"}}
                """, DynadotHttpResponse.class);

        when(requester.post(anyString(), anyString())).thenReturn(CompletableFuture.completedFuture(response));

        var status = client.createKycRequest(7, "individual").get();

        assertEquals("ACTION_REQUIRED", status.getKycStatus());
        assertEquals("https://example.com/verify", status.getKycVerificationUrl());
        verify(requester).post(eq("restful/v2/contacts/7/create_kyc_request"), bodyCaptor.capture());
        assertTrue(bodyCaptor.getValue().contains("\"type\":\"individual\""));
    }

    @Test
    void createKycRequestShouldRejectEmptyType() {
        assertThrows(IllegalArgumentException.class, () -> client.createKycRequest(7, ""));
        verifyNoInteractions(requester);
    }

}
