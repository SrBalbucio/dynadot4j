package balbucio.dynadot4j.stub;

import balbucio.dynadot4j.Dynadot;
import balbucio.dynadot4j.DynadotConfig;
import balbucio.dynadot4j.action.DomainForSale;
import balbucio.dynadot4j.action.DomainRegistration;
import balbucio.dynadot4j.model.AccountPriceLevel;
import balbucio.dynadot4j.model.BulkSearchResult;
import balbucio.dynadot4j.model.DomainInfo;
import balbucio.dynadot4j.model.Order;
import balbucio.dynadot4j.model.RegistrantContact;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Exercita o cliente real do dynadot4j contra o stub, que é o principal consumidor
 * do artefato: se o cliente mudar o contrato, este teste quebra.
 */
class DynadotClientStubTest {

    @Test
    void clientShouldSearchRegisterRenewAndManageDomainThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            List<BulkSearchResult> results = dynadot.getDomainClient()
                    .searchBulk(List.of("client-stub-test.com", "taken.com"), "USD")
                    .get(15, TimeUnit.SECONDS);
            assertEquals(2, results.size());
            assertTrue(results.get(0).isAvailable());
            assertFalse(results.get(1).isAvailable());
            assertEquals(1, results.get(0).getPriceByYearPeriod(1).orElseThrow().getPeriod());

            dynadot.getDomainClient()
                    .register(new DomainRegistration("client-stub-test.com").withDuration(1))
                    .get(15, TimeUnit.SECONDS);

            DomainInfo info = dynadot.getDomainClient()
                    .getDomain("client-stub-test.com")
                    .get(15, TimeUnit.SECONDS);
            assertNotNull(info);
            assertEquals("client-stub-test.com", info.getDomainName());
            assertNotNull(info.getExpirationDate());

            Long renewed = dynadot.getDomainClient()
                    .renew("client-stub-test.com", 2, 2026)
                    .get(15, TimeUnit.SECONDS);
            assertNotNull(renewed);
            assertTrue(renewed > System.currentTimeMillis());

            dynadot.getDomainClient()
                    .setNameservers("client-stub-test.com", List.of("ns1.example.com", "ns2.example.com"))
                    .get(15, TimeUnit.SECONDS);

            String authCode = dynadot.getDomainClient()
                    .getTransferAuthCode("client-stub-test.com")
                    .get(15, TimeUnit.SECONDS);
            assertTrue(authCode.startsWith("STUB-"));

            assertEquals("stub", dynadot.getAccountClient()
                    .getAccountInfo()
                    .get(15, TimeUnit.SECONDS)
                    .getUsername());

            List<Order> orders = dynadot.getOrderClient()
                    .getOrderHistory(1, 10)
                    .get(15, TimeUnit.SECONDS);
            assertFalse(orders.isEmpty());
            assertTrue("Completed".equalsIgnoreCase(orders.get(0).getStatus()));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clientShouldCreateAContactThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            RegistrantContact contact = RegistrantContact.builder()
                    .name("John Stub")
                    .email("john@stub.test")
                    .phoneNumber("11999999999")
                    .phoneCC("55")
                    .address("Rua de Teste 1")
                    .city("São Paulo")
                    .state("SP")
                    .zip("01000-000")
                    .country("BR")
                    .build();

            Integer contactId = dynadot.getContactClient()
                    .createContact(contact)
                    .get(15, TimeUnit.SECONDS);
            assertNotNull(contactId);
            assertTrue(contactId > 0);

            RegistrantContact loaded = dynadot.getContactClient()
                    .getContact(contactId)
                    .get(15, TimeUnit.SECONDS);
            assertEquals("John Stub", loaded.getName());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clientShouldReadAndStartContactKycThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            int contactId = dynadot.getContactClient()
                    .createContact(RegistrantContact.builder()
                            .name("Kyc Stub")
                            .email("kyc@stub.test")
                            .country("BR")
                            .build())
                    .get(15, TimeUnit.SECONDS);

            var before = dynadot.getContactClient()
                    .getKycInfo(contactId)
                    .get(15, TimeUnit.SECONDS);
            assertEquals("NOT_STARTED", before.getKycStatus());

            var started = dynadot.getContactClient()
                    .createKycRequest(contactId, "individual")
                    .get(15, TimeUnit.SECONDS);
            assertEquals("ACTION_REQUIRED", started.getKycStatus());
            assertNotNull(started.getKycVerificationUrl());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clientShouldDeleteOtherRegistrarDomainThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            dynadot.getAftermarketClient()
                    .deleteOtherRegistrarDomain("example.org")
                    .get(15, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clientShouldManageWatchlistThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            var added = dynadot.getWatchlistClient()
                    .addDomains(List.of("watch-one.com", "watch-two.net"))
                    .get(15, TimeUnit.SECONDS);
            assertEquals(2, added.getWatchIds().size());
            int watchId = added.getWatchIds().get(0);

            var listed = dynadot.getWatchlistClient()
                    .listDomains(balbucio.dynadot4j.action.WatchlistQuery.create().withTld("com"))
                    .get(15, TimeUnit.SECONDS);
            assertEquals(1, listed.getTotal());
            assertEquals("watch-one.com", listed.getItems().get(0).getDomainName());

            var loaded = dynadot.getWatchlistClient()
                    .getDomain(watchId)
                    .get(15, TimeUnit.SECONDS);
            assertEquals(watchId, loaded.getWatchId());

            dynadot.getWatchlistClient().updateDomain(watchId).get(15, TimeUnit.SECONDS);
            dynadot.getWatchlistClient().setInactive(watchId, true).get(15, TimeUnit.SECONDS);
            dynadot.getWatchlistClient().setActive(watchId).get(15, TimeUnit.SECONDS);
            dynadot.getWatchlistClient().removeDomain(watchId, true).get(15, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clientShouldSetCnnicPrivacyAutoRenewThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            assertDoesNotThrow(() -> dynadot.getDomainClient()
                    .setCnnicPrivacyAutoRenew("example.cn", true)
                    .get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clientShouldListAftermarketWithNewFiltersThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            var listings = dynadot.getAftermarketClient()
                    .getListings("USD", 1, 10, null, null, "com", 5, 12)
                    .get(15, TimeUnit.SECONDS);
            assertEquals(1, listings.getItems().size());
            assertEquals("example.com", listings.getItems().get(0).getDomain());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clientShouldSetDomainForSaleThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            DomainForSale action = DomainForSale.create("example.com")
                    .withDomainCamelCase("Example.com")
                    .withForSaleType("marketplace")
                    .withListingType("buy_now")
                    .withDescription("Anúncio de teste")
                    .withCurrency("USD")
                    .withPrice("1500");

            assertDoesNotThrow(() -> dynadot.getAftermarketClient()
                    .setForSale(action)
                    .get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void clientShouldReadDomainAppraisalDetailsThroughTheStub() throws Exception {
        ScheduledExecutorService executor = Executors.newScheduledThreadPool(2);
        try (DynadotStubServer server = DynadotStubServer.start(
                new DynadotStubServer.Config("127.0.0.1", 0, true, false))) {
            Dynadot dynadot = new Dynadot(DynadotConfig.builder()
                    .apiKey("stub")
                    .apiSecret("stub")
                    .priceLevel(AccountPriceLevel.REGULAR)
                    .endpointUrl(server.baseUrl())
                    .executorService(executor)
                    .requestThreads(0)
                    .build());

            var appraisal = dynadot.getDomainClient()
                    .getDomainAppraisalDetails("example.com")
                    .get(15, TimeUnit.SECONDS);
            assertEquals("$100.00", appraisal.getAppraisalPrice());
            assertEquals("$50.00", appraisal.getMinimumValuation());
            assertEquals("$150.00", appraisal.getMaximumValuation());
            assertEquals("normal", appraisal.getType());

            assertEquals("$100.00", dynadot.getDomainClient()
                    .getDomainAppraisal("example.com")
                    .get(15, TimeUnit.SECONDS));
        } finally {
            executor.shutdownNow();
        }
    }
}
