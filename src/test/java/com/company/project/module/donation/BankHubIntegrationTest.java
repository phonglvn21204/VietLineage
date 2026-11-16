package com.company.project.module.donation;

import com.company.project.module.donation.dto.request.BankHubEventRequest;
import com.company.project.module.donation.entity.BankHubAccount;
import com.company.project.module.donation.entity.BankHubConnection;
import com.company.project.module.donation.entity.BankHubEvent;
import com.company.project.module.donation.exception.BankHubException;
import com.company.project.module.donation.model.SePayBankAccount;
import com.company.project.module.donation.model.SePayCompany;
import com.company.project.module.donation.model.SePayLinkToken;
import com.company.project.module.donation.repository.BankHubAccountRepository;
import com.company.project.module.donation.repository.BankHubConnectionRepository;
import com.company.project.module.donation.repository.BankHubEventRepository;
import com.company.project.module.donation.repository.FundAccountVersionRepository;
import com.company.project.module.donation.service.BankHubService;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.event.EventIntegrationFixture;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.nullable;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@TestPropertySource(properties = {"app.donation.sepay.enabled=false", "app.donation.sepay.worker-enabled=false"})
class BankHubIntegrationTest extends EventIntegrationFixture {
    @MockBean private SePayBankHubClient bank;
    @Autowired private SePayBankHubProperties properties;
    @Autowired private BankHubService bankHub;
    @Autowired private BankHubConnectionRepository connections;
    @Autowired private BankHubAccountRepository bankAccounts;
    @Autowired private BankHubEventRepository bankEvents;
    @Autowired private FundAccountVersionRepository fundVersions;
    @Autowired private SePayBankAccountAccess access;
    @Autowired private JdbcTemplate jdbc;
    private String bankBase;
    private String company;
    private String providerAccount;
    private String number;

    @BeforeEach
    void provider() {
        properties.setEnabled(true);
        properties.setEventsSecretKey("synthetic-bank-events-test-secret");
        bankBase = "/api/v1/clans/" + clan.getId() + "/bank-hub";
        company = "company-" + clan.getId();
        providerAccount = "account-" + clan.getId();
        number = String.format("001%012d", clan.getId());
        AtomicInteger tokens = new AtomicInteger();
        when(bank.findOrCreateCompany(anyString())).thenAnswer(call -> {
            assertOutsideTransaction();
            assertThat(jdbc.queryForObject("select count(*) from donation_bank_hub_connections where clan_id=?",
                    Long.class, clan.getId())).isEqualTo(1);
            return new SePayCompany(company, "Synthetic clan");
        });
        when(bank.createLinkToken(anyString(), anyString(), nullable(String.class))).thenAnswer(call -> {
            assertOutsideTransaction();
            assertThat(jdbc.queryForObject("select company_id from donation_bank_hub_connections where clan_id=?",
                    String.class, clan.getId())).isEqualTo(company);
            return new SePayLinkToken("token-" + clan.getId() + "-" + tokens.incrementAndGet(),
                    "https://synthetic.invalid/hosted-link", "not-returned-to-client", LocalDateTime.now().plusMinutes(30));
        });
        when(bank.getBankAccount(anyString())).thenAnswer(call -> {
            assertOutsideTransaction();
            String requestedAccount = call.getArgument(0);
            assertThat(jdbc.queryForObject("select count(*) from donation_bank_hub_events where state='RECEIVED' "
                    + "and provider_account_id=?", Long.class, requestedAccount)).isGreaterThanOrEqualTo(1);
            return verified();
        });
    }

    @AfterEach
    void disableProvider() {
        properties.setEnabled(false);
        properties.setEventsSecretKey("");
    }

    @Test
    void ownerOnlyOnboardingAndListingUseJwtAuthority() throws Exception {
        assertThat(mvc.perform(get(bankBase)).andReturn().getResponse().getStatus()).isEqualTo(401);
        assertThat(http(reader, "GET", bankBase, null).status()).isEqualTo(403);
        assertThat(http(reader, "POST", bankBase + "/link-tokens", Map.of("expectedVersion", 0,
                "purpose", "LINK_BANK_ACCOUNT")).status()).isEqualTo(403);
        assertThat(http(owner, "GET", bankBase, null).body().at("/data/authorizationRequired").asBoolean()).isTrue();
        assertThat(http(owner, "POST", bankBase + "/link-tokens", Map.of("expectedVersion", 0,
                "purpose", "LINK_BANK_ACCOUNT", "accountNumber", "forged")).status()).isEqualTo(400);
        verifyNoInteractions(bank);
    }

    @Test
    void retryRecoversUnpersistedRemoteCompanyWithoutLosingOwnerReservationChecks() throws Exception {
        String stableName = "VietLineage Clan " + clan.getId();
        AtomicInteger lookups = new AtomicInteger();
        doAnswer(call -> {
            assertOutsideTransaction();
            assertThat(call.<String>getArgument(0)).isEqualTo(stableName);
            if (lookups.incrementAndGet() == 1) {
                // Provider company may already exist, but response recovery is temporarily unavailable.
                throw BankHubException.unavailable();
            }
            return new SePayCompany(company, stableName);
        }).when(bank).findOrCreateCompany(stableName);
        HttpResult failed = http(owner, "POST", bankBase + "/link-tokens",
                Map.of("expectedVersion", 0, "purpose", "LINK_BANK_ACCOUNT"));
        assertThat(failed.status()).isEqualTo(503);
        assertThat(currentConnection().getCompanyId()).isNull();
        assertThat(currentConnection().getRequestId()).isNull();
        assertThat(currentConnection().getAuthorizedBy()).isNull();
        startLink("LINK_BANK_ACCOUNT", null);
        assertThat(currentConnection().getCompanyId()).isEqualTo(company);
        assertThat(currentConnection().getLinkTokenXid()).isNotBlank();
        assertThat(currentConnection().getAuthorizedBy()).isNull();
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        assertEligible(linked());
        startLink("UNLINK_BANK_ACCOUNT", linked().getId());
        verify(bank, times(2)).findOrCreateCompany(stableName);
        verify(bank, never()).createCompany(anyString());
    }

    @Test
    void correlatedEventCreatesVerifiedFundAndDeduplicatesWithCommittedProviderPhases() throws Exception {
        JsonNode link = startLink("LINK_BANK_ACCOUNT", null);
        assertThat(link.path("hostedLinkUrl").asText()).isEqualTo("https://synthetic.invalid/hosted-link");
        assertThat(link.toString()).doesNotContain("not-returned-to-client", "linkToken");
        BankHubEventRequest event = linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid());
        deliver(event);
        BankHubAccount account = linked();
        assertThat(account.getAccountNumber()).isEqualTo(number);
        assertThat(account.getState()).isEqualTo("ACTIVE");
        assertEligible(account);
        long fundId = account.getFundAccount().getId();
        deliver(event);
        assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount).orElseThrow()
                .getFundAccount().getId()).isEqualTo(fundId);
        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", event.eventXid()).orElseThrow().getState()).isEqualTo("APPLIED");
        JsonNode list = http(owner, "GET", bankBase + "/accounts", null).body();
        assertThat(list.at("/data/content/0/fundAccountId").asLong()).isEqualTo(fundId);
        assertThat(list.toString()).doesNotContain("synthetic.invalid", number, "token-", "company-");
        assertThat(http(owner, "GET", bankBase, null).body().at("/data/state").asText()).isEqualTo("CONNECTED");
    }

    @Test
    void wrongTokenOrProviderCompanyCannotCreateFund() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), "forged-token"));
        assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount)).isEmpty();
        String validToken = currentConnection().getLinkTokenXid();
        doReturn(new SePayBankAccount(providerAccount, "other-company", "MBBank", "970422", "MB",
                "Synthetic holder", number, true, true, List.of())).when(bank).getBankAccount(providerAccount);
        deliver(linkedEvent(UUID.randomUUID().toString(), validToken));
        assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount)).isEmpty();
    }

    @Test
    void unlinkImmediatelySuspendsAndOldLinkCannotRestoreEligibility() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        String oldToken = currentConnection().getLinkTokenXid();
        deliver(linkedEvent(UUID.randomUUID().toString(), oldToken));
        BankHubAccount account = linked();
        startLink("UNLINK_BANK_ACCOUNT", account.getId());
        assertThat(linked().getState()).isEqualTo("SUSPENDED");
        assertIneligible(account);
        deliver(linkedEvent(UUID.randomUUID().toString(), oldToken));
        assertThat(linked().getState()).isEqualTo("SUSPENDED");
        deliver(new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_UNLINKED",
                providerAccount, currentConnection().getLinkTokenXid(), Instant.now().getEpochSecond()));
        assertThat(linked().getState()).isEqualTo("UNLINKED");
        doReturn(verified()).when(bank).getBankAccount(providerAccount);
        BankHubAccount revoked = linked();
        assertThat(http(owner, "POST", bankBase + "/accounts/" + revoked.getId() + "/refresh",
                Map.of("expectedVersion", revoked.getVersion())).status()).isEqualTo(200);
        assertThat(linked().getState()).isEqualTo("UNLINKED");
        assertIneligible(account);
    }

    @Test
    void ownershipChangePreservesFundButBlocksBothStaleOwnerAndInheritedAuthorization() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount account = linked();
        tx(() -> {
            var stored = clans.findById(clan.getId()).orElseThrow();
            stored.setOwner(reader);
            clans.saveAndFlush(stored);
        });
        assertIneligible(account);
        assertThat(http(owner, "GET", bankBase + "/accounts", null).status()).isEqualTo(403);
        assertThat(http(reader, "GET", bankBase + "/accounts", null).body()
                .at("/data/content/0/authorizedByCurrentOwner").asBoolean()).isFalse();
        assertThat(linked().getFundAccount().getId()).isEqualTo(account.getFundAccount().getId());
        assertThat(access.reconciliationAccounts()).anyMatch(a -> a.bankAccountXid().equals(providerAccount));
    }

    @Test
    void ownerChangeDuringHostedProviderIoCannotFinalizeSession() throws Exception {
        doAnswer(call -> {
            assertOutsideTransaction();
            tx(() -> {
                var stored = clans.findById(clan.getId()).orElseThrow();
                stored.setOwner(reader);
                clans.saveAndFlush(stored);
            });
            return new SePayLinkToken("stale-token", "https://synthetic.invalid/hosted-link", "private-token", LocalDateTime.now());
        }).when(bank).createLinkToken(anyString(), anyString(), nullable(String.class));
        assertThat(http(owner, "POST", bankBase + "/link-tokens", Map.of("expectedVersion", 0,
                "purpose", "LINK_BANK_ACCOUNT")).status()).isEqualTo(403);
        assertThat(currentConnection().getLinkTokenXid()).isNull();
        assertThat(currentConnection().getAuthorizedBy()).isNull();
    }

    @Test
    void providerOutageKeepsDurableEventForWorkerRetry() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        doThrow(BankHubException.unavailable()).when(bank).getBankAccount(providerAccount);
        BankHubEventRequest request = linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid());
        bankHub.receiveEvent(request);
        verify(bank, never()).getBankAccount(anyString());
        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow()
                .getAttempts()).isZero();
        int selected = bankHub.retryPendingEvents(100);
        assertThat(selected).as("pending receipt selected; nextAttemptAt=%s, now=%s",
                bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow().getNextAttemptAt(),
                Instant.now()).isGreaterThan(0);
        BankHubEvent retained = bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow();
        assertThat(retained.getState()).isEqualTo("RECEIVED");
        assertThat(retained.getAttempts()).isEqualTo(1);
        tx(() -> {
            BankHubEvent row = bankEvents.findById(retained.getId()).orElseThrow();
            row.setNextAttemptAt(Instant.now().minusSeconds(1));
            bankEvents.saveAndFlush(row);
        });
        doReturn(verified()).when(bank).getBankAccount(providerAccount);
        assertThat(bankHub.retryPendingEvents(10)).isGreaterThanOrEqualTo(1);
        assertThat(linked().getState()).isEqualTo("ACTIVE");
    }

    @Test
    void eventAuthenticationRunsBeforeBodyAndDoesNotCreateReceipt() throws Exception {
        long before = bankEvents.count();
        var response = mvc.perform(post("/api/v1/integrations/sepay/bank-events")
                .contentType(MediaType.APPLICATION_JSON).header("X-Secret-Key", "wrong-key").content("{malformed"))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(401);
        assertThat(response.getContentAsString()).doesNotContain("wrong-key", "malformed");
        assertThat(bankEvents.count()).isEqualTo(before);
        verifyNoInteractions(bank);
    }

    @Test
    void revocationReceiptBeforeFirstLinkBlocksDelayedActivationEvenWithStaleProviderActive() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        String token = currentConnection().getLinkTokenXid();
        long linkedAt = currentConnection().getLinkStartedAt().getEpochSecond();
        deliver(new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_UNLINKED",
                providerAccount, token, linkedAt + 1));
        deliver(new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_LINKED",
                providerAccount, token, linkedAt));
        assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount)).isEmpty();
    }

    @Test
    void duplicateEventIdCannotBeReboundToAnotherAccount() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        BankHubEventRequest request = linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid());
        deliver(request);
        assertThatThrownBy(() -> bankHub.receiveEvent(new BankHubEventRequest(request.eventXid(), request.eventType(),
                "other-account", request.linkTokenXid(), request.occurredAt()))).isInstanceOf(BankHubException.class);
        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow()
                .getProviderAccountId()).isEqualTo(providerAccount);
    }

    @Test
    void authenticatedWebhookAcknowledgesCommittedReceiptBeforeAnyProviderLookup() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        String eventId = UUID.randomUUID().toString();
        Map<String, Object> body = Map.of("timestamp", Instant.now().getEpochSecond(), "xid", eventId,
                "version", "1.0", "event", "BANK_ACCOUNT_LINKED", "metadata", Map.of(
                        "bank_account_xid", providerAccount, "link_token_xid", currentConnection().getLinkTokenXid(),
                        "account_number", "UNTRUSTED-WEBHOOK-NUMBER"));
        var response = mvc.perform(post("/api/v1/integrations/sepay/bank-events").contentType(MediaType.APPLICATION_JSON)
                .header("X-Secret-Key", properties.getEventsSecretKey()).content(json.writeValueAsString(body)))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(200);
        assertThat(response.getHeader("Cache-Control")).contains("no-store");
        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", eventId).orElseThrow().getState()).isEqualTo("RECEIVED");
        verify(bank, never()).getBankAccount(anyString());
        bankHub.retryPendingEvents(100);
        assertThat(linked().getAccountNumber()).isEqualTo(number);
    }

    @Test
    void receiptAtNanosecondClockTickIsImmediatelyDueAfterDatabaseRoundTrip() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        Instant fixed = Instant.ofEpochSecond(Instant.now().getEpochSecond(), 123456789);
        BankHubEventRequest request = new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_LINKED",
                providerAccount, currentConnection().getLinkTokenXid(), fixed.getEpochSecond());
        try (MockedStatic<Instant> clock = mockStatic(Instant.class, CALLS_REAL_METHODS)) {
            clock.when(Instant::now).thenReturn(fixed);
            bankHub.receiveEvent(request);
            assertThat(bankHub.retryPendingEvents(100)).isGreaterThan(0);
            BankHubEvent event = bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow();
            assertThat(event.getState()).isEqualTo("APPLIED");
            assertThat(event.getNextAttemptAt()).isEqualTo(fixed.truncatedTo(ChronoUnit.MICROS));
        }
    }

    private JsonNode startLink(String purpose, Long accountId) throws Exception {
        long version = connections.findByClanId(clan.getId()).map(BankHubConnection::getVersion).orElse(0L);
        Map<String, Object> body = accountId == null ? Map.of("expectedVersion", version, "purpose", purpose)
                : Map.of("expectedVersion", version, "purpose", purpose, "accountId", accountId);
        HttpResult response = http(owner, "POST", bankBase + "/link-tokens", body);
        assertThat(response.status()).isEqualTo(200);
        return response.body().path("data");
    }

    private void deliver(BankHubEventRequest request) {
        bankHub.receiveEvent(request);
        bankHub.retryPendingEvents(100);
    }

    private BankHubConnection currentConnection() {
        return connections.findByClanId(clan.getId()).orElseThrow();
    }

    private BankHubAccount linked() {
        return bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount).orElseThrow();
    }

    private BankHubEventRequest linkedEvent(String xid, String token) {
        return new BankHubEventRequest(xid, "BANK_ACCOUNT_LINKED", providerAccount, token, Instant.now().getEpochSecond());
    }

    private SePayBankAccount verified() {
        return new SePayBankAccount(providerAccount, company, "MBBank", "970422", "MB", "Synthetic holder",
                number, true, true, List.of());
    }

    private void assertEligible(BankHubAccount account) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> {
            var snapshot = fundVersions.findFirstByFundAccountIdOrderByConfigVersionDesc(account.getFundAccount().getId()).orElseThrow();
            assertThat(access.requireEligible(snapshot).bankAccountXid()).isEqualTo(providerAccount);
        });
    }

    private void assertIneligible(BankHubAccount account) {
        assertThatThrownBy(() -> new TransactionTemplate(transactions).execute(status -> {
            var snapshot = fundVersions.findFirstByFundAccountIdOrderByConfigVersionDesc(account.getFundAccount().getId()).orElseThrow();
            return access.requireEligible(snapshot);
        })).isInstanceOf(BankHubException.class);
    }

    private void assertOutsideTransaction() {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
    }
}
