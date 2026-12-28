package balbucio.dynadot4j.model.webhook;

import com.google.gson.Gson;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AbuseSubmittedDataTest {

    private final Gson gson = new Gson();

    @Test
    void shouldMapFields() {
        AbuseSubmittedData data = gson.fromJson("""
                {"abuse_type":"phishing","domain_name":"example.com"}
                """, AbuseSubmittedData.class);
        assertEquals("phishing", data.getAbuseType());
        assertEquals("example.com", data.getDomainName());
    }
}
