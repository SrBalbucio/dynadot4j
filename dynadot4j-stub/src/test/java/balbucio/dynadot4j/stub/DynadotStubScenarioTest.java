package balbucio.dynadot4j.stub;

import balbucio.dynadot4j.Dynadot;
import balbucio.dynadot4j.DynadotConfig;
import balbucio.dynadot4j.action.DomainForSale;
import balbucio.dynadot4j.action.DomainRegistration;
import balbucio.dynadot4j.action.DomainTransfer;
import balbucio.dynadot4j.exception.DomainRequiresInvestigationException;
import balbucio.dynadot4j.exception.DynadotHttpException;
import balbucio.dynadot4j.exception.DynadotTooManyRequestException;
import balbucio.dynadot4j.model.AccountPriceLevel;
import balbucio.dynadot4j.model.DomainTransferResult;
import balbucio.dynadot4j.model.NameServerInfo;
import balbucio.dynadot4j.model.Order;
import balbucio.dynadot4j.model.TransferStatus;
import balbucio.dynadot4j.model.TransferStatusResponse;
import org.json.JSONException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Cenários que o stub modela para os consumidores do SDK (ex.: o backend do
 * Domains): ciclo de vida da transferência, recusas do contrato oficial,
 * falhas scriptadas e o pedido de registro sob análise.
 */
class DynadotStubScenarioTest {

    private ScheduledExecutorService executor;
    private DynadotStubServer server;
    private Dynadot dynadot;

    @BeforeEach
    void start() throws Exception {
        executor = Executors.newScheduledThreadPool(2);
        server = DynadotStubServer.start(new DynadotStubServer.Config("127.0.0.1", 0, true, false));
        dynadot = new Dynadot(DynadotConfig.builder()
                .apiKey("stub")
                .apiSecret("stub")
                .priceLevel(AccountPriceLevel.REGULAR)
                .endpointUrl(server.baseUrl())
                .executorService(executor)
                .requestThreads(0)
                .build());
    }

    @AfterEach
    void stop() {
        dynadot.close();
        server.close();
        executor.shutdownNow();
    }

    @Test
    void transferInShouldFollowTheDocumentedLifecycle() throws Exception {
        String domain = "incoming.com";
        String path = "/restful/v2/domains/" + domain + "/transfer_in";

        ExecutionException missing = assertThrows(ExecutionException.class,
                () -> dynadot.getDomainClient().getTransferStatus(domain, "in").get(15, TimeUnit.SECONDS));
        assertEquals(404, ((DynadotHttpException) missing.getCause()).getStatusCode());

        DomainTransferResult result = dynadot.getDomainClient()
                .transferIn(DomainTransfer.create(domain).withAuthCode("EPP-SECRET-1"))
                .get(15, TimeUnit.SECONDS);
        // Contrato: 200/202 sem dados — o pedido é consultado depois pelo domínio.
        assertNotNull(result);
        assertNull(result.getOrderId());

        DynadotStubServer.RecordedRequest sent = server.lastRequest("POST", path);
        assertNotNull(sent);
        assertEquals("EPP-SECRET-1", sent.body().getJSONObject("domain").getString("auth_code"));
        assertEquals(1, sent.body().getJSONObject("domain").getInt("duration"));
        assertEquals("full", sent.body().getJSONObject("domain").getString("privacy"));
        assertFalse(sent.body().getBoolean("transfer_premium"));
        assertEquals("USD", sent.body().getString("currency"));
        assertTrue(sent.signed());
        assertNotNull(sent.requestId());

        TransferStatusResponse waiting = dynadot.getDomainClient().getTransferStatus(domain, "in").get(15, TimeUnit.SECONDS);
        assertEquals(1, waiting.getTransferList().size());
        assertEquals("waiting", waiting.getTransferList().get(0).getTransferStatus());
        assertTrue(waiting.getTransferList().get(0).getOrderCreatedDate() > 0);
        assertFalse(server.isRegistered(domain));

        server.completeTransfer(domain);

        List<TransferStatus> done = dynadot.getDomainClient().getTransferStatus(domain, "in")
                .get(15, TimeUnit.SECONDS).getTransferList();
        assertEquals("Transferred", done.get(0).getTransferStatus());
        assertTrue(done.get(0).getOrderCompletedDate() > 0);
        assertTrue(server.isRegistered(domain));
        assertNotNull(dynadot.getDomainClient().getDomain(domain).get(15, TimeUnit.SECONDS).getExpirationDate());

        List<NameServerInfo> nameservers = dynadot.getDomainClient().getNameservers(domain).get(15, TimeUnit.SECONDS);
        assertEquals(2, nameservers.size());
        assertEquals("ns1.dynadot.com", nameservers.get(0).getServerName());
    }

    @Test
    void transferInShouldRejectTheDocumentedMistakes() throws Exception {
        ExecutionException noAuthCode = assertThrows(ExecutionException.class,
                () -> dynadot.getDomainClient().transferIn(DomainTransfer.create("noauthcode.com")).get(15, TimeUnit.SECONDS));
        assertEquals(400, ((DynadotHttpException) noAuthCode.getCause()).getStatusCode());

        ExecutionException premium = assertThrows(ExecutionException.class,
                () -> dynadot.getDomainClient().transferIn(DomainTransfer.create("premium.com").withAuthCode("X")).get(15, TimeUnit.SECONDS));
        assertEquals(409, ((DynadotHttpException) premium.getCause()).getStatusCode());
        assertTrue(premium.getCause().getMessage().contains("premium"));

        dynadot.getDomainClient().transferIn(DomainTransfer.create("twice.com").withAuthCode("X")).get(15, TimeUnit.SECONDS);
        ExecutionException duplicate = assertThrows(ExecutionException.class,
                () -> dynadot.getDomainClient().transferIn(DomainTransfer.create("twice.com").withAuthCode("X")).get(15, TimeUnit.SECONDS));
        assertEquals(409, ((DynadotHttpException) duplicate.getCause()).getStatusCode());
        assertTrue(duplicate.getCause().getMessage().contains("already a transfer request in progress"));

        // um auth code inválido é aceito no pedido e falha depois, com o motivo no status
        server.failTransfer("twice.com", "Auth code is invalid");
        TransferStatus failed = dynadot.getDomainClient().getTransferStatus("twice.com", "in")
                .get(15, TimeUnit.SECONDS).getTransferList().get(0);
        assertEquals("Failed", failed.getTransferStatus());
        assertEquals("Auth code is invalid", failed.getFailedReason());
    }

    @Test
    void scriptedReplyShouldApplyOnlyToTheNextMatchingCall() throws Exception {
        String path = "/restful/v2/domains/ratelimited.com/transfer_in";
        server.next("post", path, DynadotStubServer.Reply.rateLimited());

        ExecutionException limited = assertThrows(ExecutionException.class,
                () -> dynadot.getDomainClient().transferIn(DomainTransfer.create("ratelimited.com").withAuthCode("X")).get(15, TimeUnit.SECONDS));
        assertTrue(limited.getCause() instanceof DynadotTooManyRequestException);
        assertEquals(429, ((DynadotTooManyRequestException) limited.getCause()).getStatusCode());

        // a segunda chamada volta ao comportamento normal do stub
        assertNotNull(dynadot.getDomainClient().transferIn(DomainTransfer.create("ratelimited.com").withAuthCode("X")).get(15, TimeUnit.SECONDS));
        assertEquals(2, server.requests("POST", path).size());
    }

    @Test
    void scriptedSetForSaleLandingPageFailureShouldSurfaceTheContractedDescription() {
        server.next("PUT", "/restful/v2/aftermarkets/domains/landing.com/for_sales",
                DynadotStubServer.Reply.error(500,
                        "Listing was successful but setting the landing page failed; please wait and try again."));

        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> dynadot.getAftermarketClient().setForSale(DomainForSale.create("landing.com")
                        .withForSaleType("marketplace")
                        .withListingType("buy_now")
                        .withDescription("x")).get(15, TimeUnit.SECONDS));
        DynadotHttpException error = (DynadotHttpException) failure.getCause();
        assertEquals(500, error.getStatusCode());
        assertTrue(error.getMessage().contains("setting the landing page failed"));
    }

    @Test
    void scriptedRawReplyShouldSurfaceAsATransportShapedFailure() {
        server.next("POST", "/restful/v2/domains/broken.com/transfer_in",
                DynadotStubServer.Reply.raw(502, "<html>bad gateway</html>"));

        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> dynadot.getDomainClient().transferIn(DomainTransfer.create("broken.com").withAuthCode("X")).get(15, TimeUnit.SECONDS));
        assertFalse(failure.getCause() instanceof DynadotHttpException);
        assertTrue(failure.getCause() instanceof JSONException);
    }

    @Test
    void scriptedDelayShouldHoldTheResponse() {
        server.next("POST", "/restful/v2/domains/slow.com/transfer_in",
                DynadotStubServer.Reply.error(500, "Unexpected internal server error , please contact our support.").afterDelay(600));

        long started = System.nanoTime();
        ExecutionException failure = assertThrows(ExecutionException.class,
                () -> dynadot.getDomainClient().transferIn(DomainTransfer.create("slow.com").withAuthCode("X")).get(15, TimeUnit.SECONDS));
        long elapsedMillis = (System.nanoTime() - started) / 1_000_000;

        assertEquals(500, ((DynadotHttpException) failure.getCause()).getStatusCode());
        assertTrue(elapsedMillis >= 500, "expected the scripted delay to be respected, took " + elapsedMillis + "ms");
    }

    @Test
    void registerUnderInvestigationShouldResolveThroughTheOrder() throws Exception {
        server.setRegisterInvestigation(true);

        ExecutionException investigation = assertThrows(ExecutionException.class,
                () -> dynadot.getDomainClient().register(new DomainRegistration("investigation.com").withDuration(1)).get(15, TimeUnit.SECONDS));
        assertTrue(investigation.getCause() instanceof DomainRequiresInvestigationException);
        String orderId = ((DomainRequiresInvestigationException) investigation.getCause()).getOrderId();
        assertNotNull(orderId);
        assertFalse(server.isRegistered("investigation.com"));

        Order pending = dynadot.getOrderClient().getOrderStatus(orderId).get(15, TimeUnit.SECONDS);
        assertNotNull(pending);
        assertEquals("Under Investigation", pending.getStatus());

        server.completeOrder(Integer.parseInt(orderId));

        Order completed = dynadot.getOrderClient().getOrderStatus(orderId).get(15, TimeUnit.SECONDS);
        assertTrue("Completed".equalsIgnoreCase(completed.getStatus()));
        assertTrue(server.isRegistered("investigation.com"));
        assertEquals("investigation.com", dynadot.getDomainClient().getDomain("investigation.com").get(15, TimeUnit.SECONDS).getDomainName());
    }

    @Test
    void transferInMayAnswer202Accepted() throws Exception {
        server.setTransferResponds202(true);

        assertNotNull(dynadot.getDomainClient().transferIn(DomainTransfer.create("accepted.com").withAuthCode("X")).get(15, TimeUnit.SECONDS));
        assertEquals(1, dynadot.getDomainClient().getTransferStatus("accepted.com", "in").get(15, TimeUnit.SECONDS).getTransferList().size());
    }

    @Test
    void setNameserversShouldStoreTheDocumentedListKey() throws Exception {
        dynadot.getDomainClient().register(new DomainRegistration("ns-test.com").withDuration(1)).get(15, TimeUnit.SECONDS);
        dynadot.getDomainClient().setNameservers("ns-test.com", List.of("ns1.example.com", "ns2.example.com")).get(15, TimeUnit.SECONDS);

        List<NameServerInfo> nameservers = dynadot.getDomainClient().getNameservers("ns-test.com").get(15, TimeUnit.SECONDS);
        assertEquals(List.of("ns1.example.com", "ns2.example.com"),
                nameservers.stream().map(NameServerInfo::getServerName).toList());
    }
}
