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
import com.company.project.module.user.enums.UserStatus;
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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.data.domain.Pageable;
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
import static org.mockito.Mockito.clearInvocations;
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

    @ParameterizedTest
    @ValueSource(strings = {"null", "missing-id", "blank-id", "long-id"})
    void malformedCompanyResponseClearsOnlyItsPendingReservation(String invalid) throws Exception {
        SePayCompany response = switch (invalid) {
            case "null" -> null;
            case "missing-id" -> new SePayCompany(null, "Synthetic");
            case "blank-id" -> new SePayCompany(" ", "Synthetic");
            case "long-id" -> new SePayCompany("x".repeat(129), "Synthetic");
            default -> throw new IllegalArgumentException(invalid);
        };
        doReturn(response).when(bank).findOrCreateCompany(anyString());
        var result = http(owner, "POST", bankBase + "/link-tokens", Map.of("expectedVersion", 0, "purpose", "LINK_BANK_ACCOUNT"));
        assertThat(result.status()).isEqualTo(503);
        var connection = currentConnection();
        assertThat(connection.getRequestId()).isNull();
        assertThat(connection.getCompanyId()).isNull();
        assertThat(connection.getAuthorizedBy()).isNull();
        assertThat(bankAccounts.findByClanId(clan.getId(), Pageable.unpaged()).getTotalElements()).isZero();
        verify(bank, never()).createLinkToken(anyString(), anyString(), nullable(String.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "missing-id", "blank-id", "long-id", "missing-url", "http-url"})
    void malformedHostedLinkDoesNotAuthorizeOrStrandTheOwnerSession(String invalid) throws Exception {
        SePayLinkToken response = switch (invalid) {
            case "null" -> null;
            case "missing-id" -> new SePayLinkToken(null, "https://synthetic.invalid/link", "synthetic", LocalDateTime.now());
            case "blank-id" -> new SePayLinkToken(" ", "https://synthetic.invalid/link", "synthetic", LocalDateTime.now());
            case "long-id" -> new SePayLinkToken("x".repeat(129), "https://synthetic.invalid/link", "synthetic", LocalDateTime.now());
            case "missing-url" -> new SePayLinkToken("token", null, "synthetic", LocalDateTime.now());
            case "http-url" -> new SePayLinkToken("token", "http://synthetic.invalid/link", "synthetic", LocalDateTime.now());
            default -> throw new IllegalArgumentException(invalid);
        };
        doReturn(response).when(bank).createLinkToken(anyString(), anyString(), nullable(String.class));
        var result = http(owner, "POST", bankBase + "/link-tokens", Map.of("expectedVersion", 0, "purpose", "LINK_BANK_ACCOUNT"));
        assertThat(result.status()).isEqualTo(503);
        var connection = currentConnection();
        assertThat(connection.getRequestId()).isNull();
        assertThat(connection.getLinkTokenXid()).isNull();
        assertThat(connection.getCompanyId()).isEqualTo(company);
        assertThat(connection.getAuthorizedBy()).isNull();
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?", Long.class, clan.getId())).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"authorized", "no-actor", "former-owner", "other-environment", "pending",
            "pending-without-authority", "missing-expiry", "expired", "expiry-without-request"})
    void connectionStatusRequiresBothCurrentAuthorityAndACompleteUnexpiredSession(String state) throws Exception {
        var connection = BankHubConnection.builder().clan(clan).environment(state.equals("other-environment") ? "LIVE" : "SANDBOX")
                .companyId(company).authorizedBy(state.equals("no-actor") || state.equals("pending-without-authority") ? null
                        : state.equals("former-owner") ? reader : owner).build();
        if (List.of("pending", "pending-without-authority", "missing-expiry", "expired").contains(state)) {
            connection.setRequestId(UUID.randomUUID().toString());
        }
        if (!state.equals("missing-expiry")) {
            connection.setLinkExpiresAt(state.equals("expired") ? Instant.now().minusSeconds(60) : Instant.now().plusSeconds(300));
        }
        connections.saveAndFlush(connection);
        var result = http(owner, "GET", bankBase, null);
        assertThat(result.status()).isEqualTo(200);
        boolean pending = state.equals("pending") || state.equals("pending-without-authority");
        boolean reauthorize = List.of("no-actor", "former-owner", "other-environment", "pending-without-authority").contains(state);
        assertThat(result.body().at("/data/state").asText()).isEqualTo(pending ? "PENDING"
                : reauthorize ? "REAUTHORIZATION_REQUIRED" : "CONNECTED");
        assertThat(result.body().at("/data/authorizationRequired").asBoolean()).isEqualTo(reauthorize);
        assertThat(result.body().at("/data/pendingUntil").isTextual()).isEqualTo(pending);
        verifyNoInteractions(bank);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "version", "environment"})
    void reservationConflictsDoNotCallProviderOrOverwriteTheExistingSession(String conflict) throws Exception {
        var connection = connections.saveAndFlush(BankHubConnection.builder().clan(clan)
                .environment(conflict.equals("environment") ? "LIVE" : "SANDBOX").companyId(company)
                .requestId(conflict.equals("pending") ? UUID.randomUUID().toString() : null)
                .linkExpiresAt(Instant.now().plusSeconds(300)).build());
        String request = connection.getRequestId();
        var result = http(owner, "POST", bankBase + "/link-tokens", Map.of("expectedVersion",
                conflict.equals("version") ? connection.getVersion() + 1 : connection.getVersion(), "purpose", "LINK_BANK_ACCOUNT"));
        assertThat(result.status()).isEqualTo(409);
        assertThat(currentConnection().getRequestId()).isEqualTo(request);
        assertThat(currentConnection().getCompanyId()).isEqualTo(company);
        verifyNoInteractions(bank);
    }

    @ParameterizedTest
    @ValueSource(strings = {"type", "token", "time"})
    void immutableReceiptCannotBeReboundToAnotherProviderFact(String changed) throws Exception {
        String xid = UUID.randomUUID().toString();
        var first = linkedEvent(xid, "synthetic-link");
        bankHub.receiveEvent(first);
        var replacement = new BankHubEventRequest(xid, changed.equals("type") ? "BANK_ACCOUNT_UNLINKED" : first.eventType(),
                providerAccount, changed.equals("token") ? "different-link" : first.linkTokenXid(),
                first.occurredAt() + (changed.equals("time") ? 1 : 0));
        var prior = bankEvents.findByEnvironmentAndEventXid("SANDBOX", xid).orElseThrow();
        assertThatThrownBy(() -> bankHub.receiveEvent(replacement)).isInstanceOf(BankHubException.class);
        var after = bankEvents.findByEnvironmentAndEventXid("SANDBOX", xid).orElseThrow();
        assertThat(after.getId()).isEqualTo(prior.getId());
        assertThat(after.getEventType()).isEqualTo(first.eventType());
        assertThat(after.getLinkTokenXid()).isEqualTo(first.linkTokenXid());
        assertThat(after.getOccurredAt()).isEqualTo(first.occurredAt());
        verifyNoInteractions(bank);
    }

    @ParameterizedTest
    @ValueSource(strings = {"request", "started", "expiry", "before-start", "after-expiry", "actor",
            "inactive-actor", "different-actor", "owner", "account", "purpose", "reactivation-purpose", "token"})
    void providerCallbackCannotAuthorizeAnIncompleteExpiredOrChangedOwnerReservation(String changed) throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        var connection = currentConnection();
        String originalToken = connection.getLinkTokenXid();
        long occurred = Instant.now().getEpochSecond();
        switch (changed) {
            case "request" -> connection.setRequestId(null);
            case "started" -> connection.setLinkStartedAt(null);
            case "expiry" -> connection.setLinkExpiresAt(null);
            case "before-start" -> connection.setLinkStartedAt(Instant.now().plusSeconds(60));
            case "after-expiry" -> connection.setLinkExpiresAt(Instant.now().minusSeconds(60));
            case "actor" -> connection.setPendingActor(null);
            case "inactive-actor" -> {
                owner.setStatus(UserStatus.INACTIVE);
                users.saveAndFlush(owner);
            }
            case "different-actor" -> connection.setPendingActor(reader);
            case "owner" -> {
                clan.setOwner(null);
                clans.saveAndFlush(clan);
            }
            case "account" -> connection.setPendingAccountId("other-account");
            case "purpose" -> connection.setLinkPurpose("UNLINK_BANK_ACCOUNT");
            case "reactivation-purpose" -> { }
            case "token" -> {
                connection.setRequestId(null);
                connection.setLinkTokenXid(null);
            }
            default -> throw new IllegalArgumentException(changed);
        }
        connections.saveAndFlush(connection);
        String xid = UUID.randomUUID().toString();
        deliver(new BankHubEventRequest(xid, changed.equals("reactivation-purpose")
                ? "BANK_ACCOUNT_REACTIVATED" : "BANK_ACCOUNT_LINKED", providerAccount, originalToken, occurred));
        var event = bankEvents.findByEnvironmentAndEventXid("SANDBOX", xid).orElseThrow();
        assertThat(event.getState()).isEqualTo("REJECTED");
        assertThat(currentConnection().getAuthorizedBy()).isNull();
        assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?", Long.class, clan.getId())).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"provider-id", "bank", "account", "holder", "company"})
    void refreshingCannotReplaceAnyPartOfTheVerifiedBankIdentity(String changed) throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        var account = linked();
        long version = account.getVersion();
        Long fundId = account.getFundAccount().getId();
        doReturn(new SePayBankAccount(changed.equals("provider-id") ? "other-" + providerAccount : providerAccount,
                changed.equals("company") ? "other-company" : company, "MBBank", "970422",
                changed.equals("bank") ? "OTHER" : "MB", changed.equals("holder") ? "Other holder" : "Synthetic holder",
                changed.equals("account") ? "999999" : number, true, true, List.of()))
                .when(bank).getBankAccount(providerAccount);
        var result = http(owner, "POST", bankBase + "/accounts/" + account.getId() + "/refresh", Map.of("expectedVersion", version));
        assertThat(result.status()).isEqualTo(409);
        assertThat(result.body().path("errorCode").asText()).isEqualTo("DONATION_BANK_LINK_CONFLICT");
        var after = linked();
        assertThat(after.getVersion()).isEqualTo(version);
        assertThat(after.getBankCode()).isEqualTo("MB");
        assertThat(after.getAccountNumber()).isEqualTo(number);
        assertThat(after.getHolderName()).isEqualTo("Synthetic holder");
        assertThat(after.getFundAccount().getId()).isEqualTo(fundId);
        assertEligible(after);
    }

    @Test
    void refreshCanRemoveEligibilityButCannotInventNewConsent() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        var account = linked();
        Long fund = account.getFundAccount().getId();
        doReturn(new SePayBankAccount(providerAccount, company, "MBBank", "970422", "MB", "Synthetic holder",
                number, true, false, List.of())).when(bank).getBankAccount(providerAccount);
        var result = http(owner, "POST", bankBase + "/accounts/" + account.getId() + "/refresh",
                Map.of("expectedVersion", account.getVersion()));
        assertThat(result.status()).isEqualTo(200);
        assertThat(linked().getState()).isEqualTo("INACTIVE");
        assertThat(linked().getFundAccount().getId()).isEqualTo(fund);
        assertIneligible(linked());
        doReturn(verified()).when(bank).getBankAccount(providerAccount);
        var second = http(owner, "POST", bankBase + "/accounts/" + account.getId() + "/refresh",
                Map.of("expectedVersion", linked().getVersion()));
        assertThat(second.status()).isEqualTo(200);
        assertThat(linked().getState()).isEqualTo("INACTIVE");
        assertIneligible(linked());
    }

    @Test
    void changingAccountVersionDuringProviderIoCannotRestoreTheOldLocalState() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        var account = linked();
        long version = account.getVersion();
        doAnswer(call -> {
            assertOutsideTransaction();
            var current = linked();
            current.setState("SUSPENDED");
            bankAccounts.saveAndFlush(current);
            return verified();
        }).when(bank).getBankAccount(providerAccount);
        var result = http(owner, "POST", bankBase + "/accounts/" + account.getId() + "/refresh", Map.of("expectedVersion", version));
        assertThat(result.status()).isEqualTo(409);
        assertThat(linked().getState()).isEqualTo("SUSPENDED");
        assertThat(linked().getVersion()).isEqualTo(version + 1);
        assertIneligible(linked());
    }

    @Test
    void callbackBeforeLinkTokenCommitWaitsForTheOwnerReservation() throws Exception {
        String token = "early-token-" + clan.getId();
        String eventId = UUID.randomUUID().toString();
        long fundsBefore = jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?",
                Long.class, clan.getId());
        doAnswer(call -> {
            assertOutsideTransaction();
            Instant admittedAt = Instant.now();
            bankHub.receiveEvent(linkedEvent(eventId, token));
            assertThat(bankHub.retryPendingEvents(100)).isGreaterThan(0);
            BankHubEvent deferred = bankEvents.findByEnvironmentAndEventXid("SANDBOX", eventId).orElseThrow();
            assertThat(deferred.getState()).isEqualTo("RECEIVED");
            assertThat(deferred.getAttempts()).isZero();
            assertThat(deferred.getNextAttemptAt()).isAfter(admittedAt);
            assertThat(currentConnection().getRequestId()).isNotNull();
            assertThat(currentConnection().getLinkTokenXid()).isNull();
            assertThat(currentConnection().getAuthorizedBy()).isNull();
            assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount)).isEmpty();
            assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?",
                    Long.class, clan.getId())).isEqualTo(fundsBefore);
            return new SePayLinkToken(token, "https://synthetic.invalid/hosted-link", "private-token",
                    LocalDateTime.now().plusMinutes(30));
        }).when(bank).createLinkToken(anyString(), anyString(), nullable(String.class));

        startLink("LINK_BANK_ACCOUNT", null);
        assertThat(currentConnection().getLinkTokenXid()).isEqualTo(token);
        tx(() -> {
            BankHubEvent row = bankEvents.findByEnvironmentAndEventXid("SANDBOX", eventId).orElseThrow();
            row.setNextAttemptAt(Instant.now().minusSeconds(1));
            bankEvents.saveAndFlush(row);
        });
        assertThat(bankHub.retryPendingEvents(100)).isGreaterThan(0);
        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", eventId).orElseThrow().getState())
                .isEqualTo("APPLIED");
        assertThat(linked().getState()).isEqualTo("ACTIVE");
        assertThat(currentConnection().getRequestId()).isNull();
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?",
                Long.class, clan.getId())).isEqualTo(fundsBefore + 1);
        assertEligible(linked());
    }

    @Test
    void inactiveProviderAccountCannotAuthorizeOrCreateFundUntilAnActiveRetry() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        long fundsBefore = jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?",
                Long.class, clan.getId());
        doReturn(new SePayBankAccount(providerAccount, company, "MBBank", "970422", "MB", "Synthetic holder",
                number, true, false, List.of())).when(bank).getBankAccount(providerAccount);
        BankHubEventRequest request = linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid());
        Instant admittedAt = Instant.now();

        deliver(request);

        BankHubEvent deferred = bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow();
        assertThat(deferred.getState()).isEqualTo("RECEIVED");
        assertThat(deferred.getAttempts()).isZero();
        assertThat(deferred.getNextAttemptAt()).isAfter(admittedAt);
        assertThat(currentConnection().getAuthorizedBy()).isNull();
        assertThat(currentConnection().getRequestId()).isNotNull();
        assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?",
                Long.class, clan.getId())).isEqualTo(fundsBefore);
        tx(() -> {
            BankHubEvent row = bankEvents.findById(deferred.getId()).orElseThrow();
            row.setNextAttemptAt(Instant.now().minusSeconds(1));
            bankEvents.saveAndFlush(row);
        });
        doReturn(verified()).when(bank).getBankAccount(providerAccount);

        assertThat(bankHub.retryPendingEvents(100)).isGreaterThan(0);
        assertThat(bankEvents.findById(deferred.getId()).orElseThrow().getState()).isEqualTo("APPLIED");
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?",
                Long.class, clan.getId())).isEqualTo(fundsBefore + 1);
        assertEligible(linked());
    }

    @Test
    void reactivationCannotReplaceTheVerifiedFundIdentity() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount original = linked();
        long fundId = original.getFundAccount().getId();
        startLink("UNLINK_BANK_ACCOUNT", original.getId());
        deliver(new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_UNLINKED",
                providerAccount, currentConnection().getLinkTokenXid(), Instant.now().getEpochSecond()));
        assertThat(linked().getState()).isEqualTo("UNLINKED");
        long revokedAt = linked().getLastEventAt();
        startLink("REACTIVATE_BANK_ACCOUNT", original.getId());
        BankHubConnection reservation = currentConnection();
        long reactivatedAt = Math.max(reservation.getLinkStartedAt().getEpochSecond(), revokedAt + 1);
        assertThat(reactivatedAt).isLessThanOrEqualTo(reservation.getLinkExpiresAt().getEpochSecond());
        doReturn(new SePayBankAccount(providerAccount, company, "MBBank", "970422", "MB", "Synthetic holder",
                number + "9", true, true, List.of())).when(bank).getBankAccount(providerAccount);
        String eventId = UUID.randomUUID().toString();

        deliver(new BankHubEventRequest(eventId, "BANK_ACCOUNT_REACTIVATED", providerAccount,
                reservation.getLinkTokenXid(), reactivatedAt));

        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", eventId).orElseThrow().getState())
                .isEqualTo("REJECTED");
        BankHubAccount retained = linked();
        assertThat(retained.getState()).isEqualTo("UNLINKED");
        assertThat(retained.getAccountNumber()).isEqualTo(number);
        assertThat(retained.getFundAccount().getId()).isEqualTo(fundId);
        assertThat(retained.getLastEventAt()).isEqualTo(revokedAt);
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?",
                Long.class, clan.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from fund_account_versions where fund_account_id=?",
                Long.class, fundId)).isEqualTo(1);
        assertIneligible(retained);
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

    @ParameterizedTest
    @ValueSource(strings = {"missing-expiry", "expired", "expiry-without-request"})
    void onlyAnUnexpiredCompleteReservationBlocksANewHostedLink(String priorState) throws Exception {
        String oldRequest = priorState.equals("expiry-without-request") ? null : UUID.randomUUID().toString();
        connections.saveAndFlush(BankHubConnection.builder().clan(clan).environment("SANDBOX")
                .companyId(company).requestId(oldRequest).linkTokenXid("old-token-" + clan.getId())
                .linkExpiresAt(priorState.equals("missing-expiry") ? null
                        : priorState.equals("expired") ? Instant.now().minusSeconds(60) : Instant.now().plusSeconds(300))
                .build());

        JsonNode response = startLink("LINK_BANK_ACCOUNT", null);

        BankHubConnection current = currentConnection();
        assertThat(current.getRequestId()).isNotBlank().isNotEqualTo(oldRequest);
        assertThat(current.getLinkTokenXid()).isEqualTo("token-" + clan.getId() + "-1");
        assertThat(current.getLinkPurpose()).isEqualTo("LINK_BANK_ACCOUNT");
        assertThat(current.getPendingActor().getId()).isEqualTo(owner.getId());
        assertThat(current.getAuthorizedBy()).isNull();
        assertThat(response.path("hostedLinkUrl").asText()).isEqualTo("https://synthetic.invalid/hosted-link");
        assertThat(bankAccounts.findByClanId(clan.getId(), Pageable.unpaged()).getTotalElements()).isZero();
        verify(bank, never()).findOrCreateCompany(anyString());
        verify(bank, times(1)).createLinkToken(company, "LINK_BANK_ACCOUNT", null);
    }

    @Test
    void activeAccountCannotStartAReactivationOrAcquireAnotherReservation() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount account = linked();
        long connectionVersion = currentConnection().getVersion();
        clearInvocations(bank);

        HttpResult response = http(owner, "POST", bankBase + "/link-tokens", Map.of(
                "expectedVersion", connectionVersion, "purpose", "REACTIVATE_BANK_ACCOUNT", "accountId", account.getId()));

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.body().path("errorCode").asText()).isEqualTo("DONATION_BANK_LINK_CONFLICT");
        assertThat(currentConnection().getRequestId()).isNull();
        assertThat(currentConnection().getVersion()).isEqualTo(connectionVersion);
        assertThat(linked().getState()).isEqualTo("ACTIVE");
        assertThat(linked().getVersion()).isEqualTo(account.getVersion());
        assertEligible(linked());
        verifyNoInteractions(bank);
    }

    @ParameterizedTest
    @ValueSource(strings = {"stale-version", "other-environment"})
    void refreshRejectsStaleVersionOrEnvironmentBeforeProviderIo(String conflict) throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount account = linked();
        clearInvocations(bank);
        String configuredBaseUrl = properties.getBaseUrl();
        try {
            if (conflict.equals("other-environment")) {
                properties.setBaseUrl("https://bankhub-api.sepay.vn");
            }
            HttpResult response = http(owner, "POST", bankBase + "/accounts/" + account.getId() + "/refresh",
                    Map.of("expectedVersion", account.getVersion() + (conflict.equals("stale-version") ? 1 : 0)));

            assertThat(response.status()).isEqualTo(409);
            assertThat(response.body().path("errorCode").asText()).isEqualTo(conflict.equals("stale-version")
                    ? "DONATION_VERSION_CONFLICT" : "DONATION_BANK_LINK_CONFLICT");
            BankHubAccount after = bankAccounts.findById(account.getId()).orElseThrow();
            assertThat(after.getVersion()).isEqualTo(account.getVersion());
            assertThat(after.getVerifiedAt()).isEqualTo(account.getVerifiedAt());
            assertThat(after.getState()).isEqualTo("ACTIVE");
            assertThat(after.getFundAccount().getId()).isEqualTo(account.getFundAccount().getId());
            verifyNoInteractions(bank);
        } finally {
            properties.setBaseUrl(configuredBaseUrl);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"link", "refresh", "event"})
    void disabledBankHubRejectsCommandsWithoutChangingVerifiedAccountOrCallingProvider(String command) throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount before = linked();
        long connectionVersion = currentConnection().getVersion();
        long receiptCount = bankEvents.count();
        clearInvocations(bank);
        properties.setEnabled(false);

        if (command.equals("event")) {
            assertThatThrownBy(() -> bankHub.receiveEvent(linkedEvent(UUID.randomUUID().toString(), "unused-token")))
                    .isInstanceOf(BankHubException.class)
                    .hasMessage("Bank connection is unavailable");
        } else {
            String path = command.equals("link") ? bankBase + "/link-tokens"
                    : bankBase + "/accounts/" + before.getId() + "/refresh";
            Map<String, Object> body = command.equals("link")
                    ? Map.of("expectedVersion", connectionVersion, "purpose", "LINK_BANK_ACCOUNT")
                    : Map.of("expectedVersion", before.getVersion());
            HttpResult response = http(owner, "POST", path, body);
            assertThat(response.status()).isEqualTo(503);
            assertThat(response.body().path("errorCode").asText()).isEqualTo("DONATION_BANK_UNAVAILABLE");
        }

        assertThat(bankEvents.count()).isEqualTo(receiptCount);
        assertThat(currentConnection().getVersion()).isEqualTo(connectionVersion);
        assertThat(currentConnection().getRequestId()).isNull();
        assertThat(linked().getVersion()).isEqualTo(before.getVersion());
        assertThat(linked().getVerifiedAt()).isEqualTo(before.getVerifiedAt());
        assertThat(linked().getState()).isEqualTo("ACTIVE");
        verifyNoInteractions(bank);
    }

    @Test
    void disabledWorkerLeavesDueReceiptUntouchedUntilItIsEnabledAgain() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        BankHubEventRequest request = linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid());
        bankHub.receiveEvent(request);
        BankHubEvent before = bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow();
        clearInvocations(bank);
        properties.setEnabled(false);

        assertThat(bankHub.retryPendingEvents(100)).isZero();

        BankHubEvent untouched = bankEvents.findById(before.getId()).orElseThrow();
        assertThat(untouched.getState()).isEqualTo("RECEIVED");
        assertThat(untouched.getVersion()).isEqualTo(before.getVersion());
        assertThat(untouched.getAttempts()).isZero();
        assertThat(untouched.getNextAttemptAt()).isEqualTo(before.getNextAttemptAt());
        assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount)).isEmpty();
        verifyNoInteractions(bank);

        properties.setEnabled(true);
        assertThat(bankHub.retryPendingEvents(100)).isGreaterThan(0);
        assertThat(bankEvents.findById(before.getId()).orElseThrow().getState()).isEqualTo("APPLIED");
        assertEligible(linked());
    }

    @ParameterizedTest
    @ValueSource(strings = {"BANK_ACCOUNT_LINKED", "BANK_ACCOUNT_REACTIVATED", "BANK_ACCOUNT_UNLINKED", "BANK_ACCOUNT_INACTIVATED"})
    void uncorrelatedLifecycleReceiptIsIgnoredWithoutCreatingAConnectionOrFund(String eventType) {
        String eventId = UUID.randomUUID().toString();

        deliver(new BankHubEventRequest(eventId, eventType, providerAccount, null, Instant.now().getEpochSecond()));

        BankHubEvent receipt = bankEvents.findByEnvironmentAndEventXid("SANDBOX", eventId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo("IGNORED");
        assertThat(receipt.getAttempts()).isZero();
        assertThat(connections.findByClanId(clan.getId())).isEmpty();
        assertThat(bankAccounts.findByEnvironmentAndProviderAccountId("SANDBOX", providerAccount)).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?", Long.class, clan.getId())).isZero();
        verify(bank, never()).findOrCreateCompany(anyString());
        verify(bank, never()).createLinkToken(anyString(), anyString(), nullable(String.class));
        if (eventType.equals("BANK_ACCOUNT_UNLINKED") || eventType.equals("BANK_ACCOUNT_INACTIVATED")) {
            verifyNoInteractions(bank);
        } else {
            verify(bank, times(1)).getBankAccount(providerAccount);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"BANK_ACCOUNT_UNLINKED", "BANK_ACCOUNT_INACTIVATED"})
    void providerRevocationWithoutHostedTokenStillRemovesEligibilityAndPreservesFund(String eventType) throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount before = linked();
        String eventId = UUID.randomUUID().toString();
        long revokedAt = before.getLastEventAt() + 1;
        clearInvocations(bank);

        deliver(new BankHubEventRequest(eventId, eventType, providerAccount, null, revokedAt));

        BankHubAccount after = linked();
        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", eventId).orElseThrow().getState()).isEqualTo("APPLIED");
        assertThat(after.getState()).isEqualTo(eventType.equals("BANK_ACCOUNT_UNLINKED") ? "UNLINKED" : "INACTIVE");
        assertThat(after.getLastEventAt()).isEqualTo(revokedAt);
        assertThat(after.getFundAccount().getId()).isEqualTo(before.getFundAccount().getId());
        assertThat(jdbc.queryForObject("select count(*) from fund_account_versions where fund_account_id=?",
                Long.class, before.getFundAccount().getId())).isEqualTo(1);
        assertIneligible(after);
        verifyNoInteractions(bank);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BANK_ACCOUNT_UNLINKED", "BANK_ACCOUNT_INACTIVATED"})
    void olderRevocationCannotOverwriteANewerVerifiedAccountState(String eventType) throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount before = linked();
        String eventId = UUID.randomUUID().toString();
        clearInvocations(bank);

        deliver(new BankHubEventRequest(eventId, eventType, providerAccount, null, before.getLastEventAt() - 1));

        BankHubAccount after = linked();
        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", eventId).orElseThrow().getState()).isEqualTo("IGNORED");
        assertThat(after.getState()).isEqualTo("ACTIVE");
        assertThat(after.getVersion()).isEqualTo(before.getVersion());
        assertThat(after.getLastEventAt()).isEqualTo(before.getLastEventAt());
        assertThat(after.getVerifiedAt()).isEqualTo(before.getVerifiedAt());
        assertEligible(after);
        verifyNoInteractions(bank);
    }

    @ParameterizedTest
    @ValueSource(strings = {"replaced-request", "missing-expiry", "expired"})
    void lateHostedResponseCannotFinalizeAnInvalidReservationOrClearItsSuccessor(String changed) throws Exception {
        String successorRequest = UUID.randomUUID().toString();
        String successorToken = "successor-token-" + clan.getId();
        doAnswer(call -> {
            assertOutsideTransaction();
            tx(() -> {
                BankHubConnection current = currentConnection();
                if (changed.equals("replaced-request")) {
                    current.setRequestId(successorRequest);
                    current.setLinkTokenXid(successorToken);
                } else {
                    current.setLinkExpiresAt(changed.equals("missing-expiry") ? null : Instant.now().minusSeconds(1));
                }
                connections.saveAndFlush(current);
            });
            return new SePayLinkToken("stale-hosted-token", "https://synthetic.invalid/late", "private-token", LocalDateTime.now());
        }).when(bank).createLinkToken(anyString(), anyString(), nullable(String.class));

        HttpResult response = http(owner, "POST", bankBase + "/link-tokens", Map.of("expectedVersion", 0, "purpose", "LINK_BANK_ACCOUNT"));

        assertThat(response.status()).isEqualTo(409);
        assertThat(response.body().path("errorCode").asText()).isEqualTo("DONATION_BANK_LINK_CONFLICT");
        assertThat(response.body().toString()).doesNotContain("stale-hosted-token", "https://synthetic.invalid/late");
        BankHubConnection after = currentConnection();
        assertThat(after.getCompanyId()).isEqualTo(company);
        assertThat(after.getAuthorizedBy()).isNull();
        if (changed.equals("replaced-request")) {
            assertThat(after.getRequestId()).isEqualTo(successorRequest);
            assertThat(after.getLinkTokenXid()).isEqualTo(successorToken);
            assertThat(after.getPendingActor().getId()).isEqualTo(owner.getId());
            assertThat(after.getLinkPurpose()).isEqualTo("LINK_BANK_ACCOUNT");
        } else {
            assertThat(after.getRequestId()).isNull();
            assertThat(after.getLinkTokenXid()).isNull();
            assertThat(after.getPendingActor()).isNull();
            assertThat(after.getLinkExpiresAt()).isNull();
        }
        assertThat(bankAccounts.findByClanId(clan.getId(), Pageable.unpaged()).getTotalElements()).isZero();
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?", Long.class, clan.getId())).isZero();
    }

    @Test
    void correlatedReactivationRestoresEligibilityUsingTheSameFundAndSnapshot() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount before = linked();
        long revokedAt = before.getLastEventAt() + 1;
        deliver(new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_INACTIVATED", providerAccount, null, revokedAt));
        assertIneligible(linked());
        startLink("REACTIVATE_BANK_ACCOUNT", before.getId());
        BankHubConnection reservation = currentConnection();
        long reactivatedAt = Math.max(reservation.getLinkStartedAt().getEpochSecond(), revokedAt + 1);
        BankHubEventRequest request = new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_REACTIVATED",
                providerAccount, reservation.getLinkTokenXid(), reactivatedAt);

        deliver(request);
        deliver(request);

        BankHubAccount after = linked();
        assertThat(bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow().getState()).isEqualTo("APPLIED");
        assertThat(after.getId()).isEqualTo(before.getId());
        assertThat(after.getFundAccount().getId()).isEqualTo(before.getFundAccount().getId());
        assertThat(after.getLastEventAt()).isEqualTo(reactivatedAt);
        assertThat(after.getAuthorizedBy().getId()).isEqualTo(owner.getId());
        assertThat(currentConnection().getRequestId()).isNull();
        assertThat(currentConnection().getAuthorizedBy().getId()).isEqualTo(owner.getId());
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?", Long.class, clan.getId())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from fund_account_versions where fund_account_id=?",
                Long.class, before.getFundAccount().getId())).isEqualTo(1);
        assertEligible(after);
    }

    @Test
    void inactiveReactivationKeepsTheReservationForRetryAndNeverReplacesTheFund() throws Exception {
        startLink("LINK_BANK_ACCOUNT", null);
        deliver(linkedEvent(UUID.randomUUID().toString(), currentConnection().getLinkTokenXid()));
        BankHubAccount before = linked();
        long revokedAt = before.getLastEventAt() + 1;
        deliver(new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_UNLINKED", providerAccount, null, revokedAt));
        startLink("REACTIVATE_BANK_ACCOUNT", before.getId());
        BankHubConnection reservation = currentConnection();
        long reactivatedAt = Math.max(reservation.getLinkStartedAt().getEpochSecond(), revokedAt + 1);
        BankHubEventRequest request = new BankHubEventRequest(UUID.randomUUID().toString(), "BANK_ACCOUNT_REACTIVATED",
                providerAccount, reservation.getLinkTokenXid(), reactivatedAt);
        doReturn(new SePayBankAccount(providerAccount, company, "MBBank", "970422", "MB", "Synthetic holder",
                number, false, false, List.of())).when(bank).getBankAccount(providerAccount);
        Instant admittedAt = Instant.now();

        deliver(request);

        BankHubEvent deferred = bankEvents.findByEnvironmentAndEventXid("SANDBOX", request.eventXid()).orElseThrow();
        assertThat(deferred.getState()).isEqualTo("RECEIVED");
        assertThat(deferred.getAttempts()).isZero();
        assertThat(deferred.getNextAttemptAt()).isAfter(admittedAt);
        assertThat(linked().getState()).isEqualTo("INACTIVE");
        assertThat(linked().getLastEventAt()).isEqualTo(revokedAt);
        assertThat(linked().getFundAccount().getId()).isEqualTo(before.getFundAccount().getId());
        assertThat(currentConnection().getRequestId()).isEqualTo(reservation.getRequestId());
        assertIneligible(linked());
        tx(() -> {
            BankHubEvent row = bankEvents.findById(deferred.getId()).orElseThrow();
            row.setNextAttemptAt(Instant.now().minusSeconds(1));
            bankEvents.saveAndFlush(row);
        });
        doReturn(verified()).when(bank).getBankAccount(providerAccount);

        assertThat(bankHub.retryPendingEvents(100)).isGreaterThan(0);

        assertThat(bankEvents.findById(deferred.getId()).orElseThrow().getState()).isEqualTo("APPLIED");
        assertThat(linked().getId()).isEqualTo(before.getId());
        assertThat(linked().getFundAccount().getId()).isEqualTo(before.getFundAccount().getId());
        assertThat(currentConnection().getRequestId()).isNull();
        assertThat(jdbc.queryForObject("select count(*) from fund_account_versions where fund_account_id=?",
                Long.class, before.getFundAccount().getId())).isEqualTo(1);
        assertEligible(linked());
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-clan", "ownerless-clan"})
    void onboardingNeedsAnExistingClanWithACurrentOwner(String unavailable) throws Exception {
        String path = bankBase;
        if (unavailable.equals("missing-clan")) {
            path = "/api/v1/clans/" + Long.MAX_VALUE + "/bank-hub";
        } else {
            tx(() -> {
                var stored = clans.findById(clan.getId()).orElseThrow();
                stored.setOwner(null);
                clans.saveAndFlush(stored);
            });
        }

        HttpResult response = http(owner, "POST", path + "/link-tokens", Map.of("expectedVersion", 0, "purpose", "LINK_BANK_ACCOUNT"));

        assertThat(response.status()).isEqualTo(unavailable.equals("missing-clan") ? 404 : 403);
        assertThat(connections.findByClanId(clan.getId())).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from fund_accounts where clan_id=?", Long.class, clan.getId())).isZero();
        verifyNoInteractions(bank);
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
