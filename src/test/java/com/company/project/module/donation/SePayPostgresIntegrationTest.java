package com.company.project.module.donation;

import com.company.project.module.donation.entity.BankHubAccount;
import com.company.project.module.donation.entity.BankHubConnection;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationPaymentIntent;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.donation.repository.BankHubAccountRepository;
import com.company.project.module.donation.repository.BankHubConnectionRepository;
import com.company.project.module.donation.repository.DonationPaymentIntentRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.donation.repository.SePayBankEventRepository;
import com.company.project.module.donation.service.DonationProviderReceiptService;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.support.MigrationHistoryAssertions;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigDecimal;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sql.DataSource;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.mockito.invocation.InvocationOnMock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@Tag("postgres-concurrency")
@TestPropertySource(properties = {
        "app.donation.sepay.enabled=true",
        "app.donation.sepay.client-id=test-client",
        "app.donation.sepay.client-secret=test-secret",
        "app.donation.sepay.ipn-api-key=test-ipn-key",
        "app.donation.sepay.events-secret-key=test-event-key",
        "app.donation.sepay.worker-enabled=false"
})
class SePayPostgresIntegrationTest extends DonationFinancialFixture {
    @MockBean private SePayBankHubClient bankHubClient;
    @SpyBean private SePayBankEventRepository bankEvents;
    @SpyBean private DonationProviderReceiptService receipts;
    @Autowired private BankHubConnectionRepository connections;
    @Autowired private BankHubAccountRepository bankAccounts;
    @Autowired private FundAccountRepository funds;
    @Autowired private DonationPaymentIntentRepository intents;
    @Autowired private DataSource dataSource;
    private final Set<Integer> backendPids = ConcurrentHashMap.newKeySet();

    @Test
    void migratedPostgresConfirmsProviderReceiptAndProtectsImmutableEvidenceAndProvenance() throws Exception {
        assertThat(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class)).isGreaterThanOrEqualTo(160000);
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version='21' and success", Long.class)).isEqualTo(1);
        Payment payment = payment(false);
        rejected("23503", () -> jdbc.update("insert into donation_sepay_reconciliation_cursors "
                + "(created_at,updated_at,version,environment,bank_account_xid,company_id,next_page) "
                + "values (now(),now(),0,'SANDBOX','unknown-native-account','synthetic-company',1)"));
        rejected("23514", () -> jdbc.update("insert into donation_sepay_reconciliation_cursors "
                + "(created_at,updated_at,version,environment,bank_account_xid,company_id,next_page,lease_token) "
                + "values (now(),now(),0,'SANDBOX',?,'synthetic-company',1,'unpaired-token')", payment.intent().getBankAccountXid()));
        ObjectNode payload = payload(payment, payment.intent().getIssuedAt());
        ipn(payload);
        Long eventId = eventId(payload);
        assertThat(saved(payment.donation()).getStatus()).isEqualTo(DonationStatus.SUCCESS);
        assertReceiptCounts(payment, 1);
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where provider_event_id=? "
                + "and source='SEPAY' and recorded_by_id is null", Long.class, eventId)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where provider_event_id=? "
                + "and source='SEPAY' and actor_id is null and proof_id is null and self_reviewed=false", Long.class, eventId)).isEqualTo(1);
        rejected("23514", () -> jdbc.update("update donation_sepay_bank_events set amount=amount+1 where id=?", eventId));
        rejected("23514", () -> jdbc.update("delete from donation_sepay_bank_events where id=?", eventId));
        rejected("23514", () -> jdbc.update("update donation_payment_intents set expires_at=expires_at+interval '1 minute' where id=?", payment.intent().getId()));
        rejected("23514", () -> jdbc.update("delete from donation_payment_intents where id=?", payment.intent().getId()));
        rejected("23514", () -> jdbc.update("update donation_bank_transactions set updated_at=updated_at where provider_event_id=?", eventId));
        rejected("23514", () -> jdbc.update("update donation_financial_entries set updated_at=updated_at where provider_event_id=?", eventId));
        rejected("23514", () -> jdbc.update("insert into donation_bank_transactions "
                + "(created_at,updated_at,donation_id,account_identity_id,direction,reference_namespace,reference_scope,reference_value,"
                + "amount,bank_occurred_at,source,provider_event_id) select now(),now(),donation_id,account_identity_id,direction,"
                + "reference_namespace,reference_scope,'wrong-reference',amount,bank_occurred_at,source,provider_event_id "
                + "from donation_bank_transactions where provider_event_id=?", eventId));
        ipn(payload);
        assertReceiptCounts(payment, 1);
        verifyNoInteractions(bankHubClient);
    }

    @Test
    void concurrentIdenticalIpnAdmissionsUseTwoPhysicalConnectionsAndProduceOneReceipt() throws Exception {
        Payment payment = payment(false);
        ObjectNode payload = payload(payment, payment.intent().getIssuedAt());
        CyclicBarrier barrier = new CyclicBarrier(2);
        AtomicInteger calls = new AtomicInteger();
        doAnswer(call -> {
            Object result = delegate(call);
            if (calls.incrementAndGet() <= 2) {
                meet(barrier);
            }
            return result;
        }).when(bankEvents).findByEnvironmentAndBankAccountXidAndTransactionId(anyString(), anyString(), anyString());
        race(() -> ipn(payload), () -> ipn(payload));
        assertThat(backendPids).hasSize(2);
        assertThat(jdbc.queryForObject("select count(*) from donation_sepay_bank_events where environment='SANDBOX' "
                + "and bank_account_xid=? and transaction_id=?", Long.class, payment.intent().getBankAccountXid(),
                payload.path("transaction_id").asText())).isEqualTo(1);
        assertReceiptCounts(payment, 1);
        assertThat(saved(payment.donation()).getVersion()).isEqualTo(1);
    }

    @Test
    void concurrentDistinctTransfersCannotCreditOneDonationTwice() throws Exception {
        Payment payment = payment(false);
        ObjectNode first = payload(payment, payment.intent().getIssuedAt());
        ObjectNode second = payload(payment, payment.intent().getIssuedAt());
        CyclicBarrier barrier = new CyclicBarrier(2);
        doAnswer(call -> {
            meet(barrier);
            return call.callRealMethod();
        }).when(receipts).confirm(anyLong(), anyLong(), anyString(), anyString(), anyString(), any(BigDecimal.class), any());
        race(() -> ipn(first), () -> ipn(second));
        assertThat(backendPids).hasSize(2);
        assertReceiptCounts(payment, 1);
        assertThat(saved(payment.donation()).getConfirmedAmount()).isEqualByComparingTo("100000");
        assertThat(jdbc.queryForObject("select count(*) from donation_sepay_bank_events where bank_account_xid=? and status='CONFIRMED'",
                Long.class, payment.intent().getBankAccountXid())).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from donation_sepay_bank_events where bank_account_xid=? "
                + "and status='REVIEW_REQUIRED' and reason='NOT_PENDING'", Long.class, payment.intent().getBankAccountXid())).isEqualTo(1);
    }

    @Test
    void expiredIntentRemainsPendingAndDatabaseRefusesExtendingItsTerms() throws Exception {
        Payment payment = payment(true);
        ObjectNode payload = payload(payment, payment.intent().getExpiresAt().plusSeconds(1));
        ipn(payload);
        assertThat(jdbc.queryForObject("select reason from donation_sepay_bank_events where id=?", String.class, eventId(payload)))
                .isEqualTo("EXPIRED");
        assertThat(saved(payment.donation()).getStatus()).isEqualTo(DonationStatus.PENDING);
        assertReceiptCounts(payment, 0);
        rejected("23514", () -> jdbc.update("update donation_payment_intents set expires_at=expires_at+interval '1 day' where id=?",
                payment.intent().getId()));
    }

    @Test
    void freshSqlLineageMigratesInSeparateDatabaseWithoutProductionVersionGuard() throws Exception {
        // This probes SQL compatibility on the current native PostgreSQL, not postgres-fresh's PG16 acceptance gate.
        try (var connection = dataSource.getConnection()) {
            assertThat(connection.getMetaData().getURL()).isEqualTo("jdbc:postgresql://127.0.0.1:15458/sepay_native");
        }
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("sepay_native");
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("sepay_test");
        assertThat(jdbc.queryForObject("select current_setting('listen_addresses')", String.class)).isEqualTo("127.0.0.1");
        assertThat(jdbc.queryForObject("select current_setting('port')", String.class)).isEqualTo("15458");
        String database = "sepay_fresh_" + UUID.randomUUID().toString().replace("-", "");
        assertThat(jdbc.queryForObject("select count(*) from pg_database where datname=?", Long.class, database)).isZero();
        // The generated identifier has only a fixed prefix and hexadecimal UUID; CREATE never replaces an existing DB.
        jdbc.execute("create database " + database);
        DriverManagerDataSource freshSource = new DriverManagerDataSource(
                "jdbc:postgresql://127.0.0.1:15458/" + database, "sepay_test", "");
        JdbcTemplate freshJdbc = new JdbcTemplate(freshSource);
        var result = Flyway.configure().dataSource(freshSource).schemas("public").defaultSchema("public")
                .locations("classpath:db/fresh-baseline", "classpath:db/fresh-upgrades")
                .baselineOnMigrate(false).load().migrate();
        MigrationHistoryAssertions.matchesSqlInventory(freshJdbc,
                "classpath:db/fresh-baseline", "classpath:db/fresh-upgrades");
        assertThat(result.migrationsExecuted).isEqualTo(freshJdbc.queryForObject(
                "select count(*) from flyway_schema_history", Integer.class));
        assertThat(freshJdbc.queryForObject("select count(*) from flyway_schema_history where version='17' and success",
                Long.class)).isEqualTo(1);
        assertThat(freshJdbc.queryForObject("select count(*) from pg_constraint c join pg_namespace n on n.oid=c.connamespace "
                + "where n.nspname='public' and c.conname in ('ck_entry_recorded_source','ck_bank_recorded_source',"
                + "'fk_payment_intent_bank_account','fk_sepay_reconciliation_account') and c.convalidated", Long.class)).isEqualTo(4);
    }

    private Payment payment(boolean expired) throws Exception {
        JsonNode fund = account();
        String providerAccountId = "native-account-" + UUID.randomUUID();
        BankHubConnection connection = connections.saveAndFlush(BankHubConnection.builder().clan(clan).environment("SANDBOX")
                .companyId("native-company-" + UUID.randomUUID()).authorizedBy(owner).build());
        bankAccounts.saveAndFlush(BankHubAccount.builder().connection(connection).clan(clan).environment("SANDBOX")
                .providerAccountId(providerAccountId).bankCode("FAKE-TEST-ONLY").accountNumber(fund.path("accountNumber").asText())
                .holderName(fund.path("holderName").asText()).qrAccountNumber(fund.path("accountNumber").asText())
                .qrHolderName(fund.path("holderName").asText()).fundAccount(funds.findById(fund.path("id").asLong()).orElseThrow())
                .authorizedBy(owner).state("ACTIVE").verifiedAt(Instant.now()).build());
        JsonNode campaign = campaign(fund, null);
        JsonNode donation;
        if (expired) {
            final Long[] donationId = new Long[1];
            tx(() -> {
                var c = campaigns.findById(campaign.path("id").asLong()).orElseThrow();
                Donation d = donations.saveAndFlush(Donation.builder().donor(reader).clan(clan).campaign(c)
                        .fundAccountVersion(c.getFundAccountVersion()).recordOrigin(DonationRecordOrigin.MVP_RECORDED)
                        .amount(BigDecimal.valueOf(100000)).currency("VND").status(DonationStatus.PENDING)
                        .confirmedAmount(BigDecimal.ZERO).refundedAmount(BigDecimal.ZERO).reservedRefundAmount(BigDecimal.ZERO)
                        .allocatedAmount(BigDecimal.ZERO).build());
                LocalDateTime start = LocalDateTime.of(2026, 1, 2, 12, 0);
                intents.saveAndFlush(DonationPaymentIntent.builder().donation(d).fundAccountVersion(c.getFundAccountVersion())
                        .environment("SANDBOX").bankAccountXid(providerAccountId).bankCode("FAKE-TEST-ONLY")
                        .accountNumber(fund.path("accountNumber").asText()).holderName(fund.path("holderName").asText())
                        .paymentCode("VL" + UUID.randomUUID().toString().replace("-", "").substring(0, 16).toUpperCase())
                        .amount(d.getAmount()).issuedAt(start).expiresAt(start.plusMinutes(30)).status("PENDING").build());
                donationId[0] = d.getId();
            });
            donation = api(reader, "GET", "/api/v1/donations/" + donationId[0], null, 200);
        } else {
            donation = pending(reader, campaign, 100000);
        }
        return new Payment(donation, intents.findByDonationId(donation.path("id").asLong()).orElseThrow());
    }

    private ObjectNode payload(Payment payment, LocalDateTime bankTime) {
        DonationPaymentIntent intent = payment.intent();
        return json.createObjectNode().put("gateway", "FAKE-TEST-ONLY").put("transaction_date", bankTime.toString())
                .put("account_number", intent.getAccountNumber()).put("bank_account_xid", intent.getBankAccountXid())
                .putNull("va").put("payment_code", intent.getPaymentCode()).put("content", "Native " + intent.getPaymentCode())
                .put("transfer_type", "credit").put("amount", 100000).put("reference_code", "NATIVE-TEST")
                .put("accumulated", 0).put("transaction_id", "native-tx-" + UUID.randomUUID());
    }

    private int ipn(ObjectNode payload) throws Exception {
        var result = mvc.perform(post("/api/v1/integrations/sepay/ipn").header("Authorization", "Apikey test-ipn-key")
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(payload))).andReturn();
        assertThat(result.getResponse().getStatus()).as("Native IPN response %s", result.getResponse().getContentAsString()).isEqualTo(200);
        return result.getResponse().getStatus();
    }

    private Long eventId(ObjectNode payload) {
        return jdbc.queryForObject("select id from donation_sepay_bank_events where environment='SANDBOX' "
                + "and bank_account_xid=? and transaction_id=?", Long.class, payload.path("bank_account_xid").asText(),
                payload.path("transaction_id").asText());
    }

    private void assertReceiptCounts(Payment payment, int expected) {
        assertThat(jdbc.queryForObject("select count(*) from donation_financial_entries where donation_id=? and source='SEPAY'",
                Long.class, payment.donation().path("id").asLong())).isEqualTo(expected);
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=? and source='SEPAY'",
                Long.class, payment.donation().path("id").asLong())).isEqualTo(expected);
        assertThat(jdbc.queryForObject("select count(*) from donation_notices n join donation_financial_entries e on e.id=n.entry_id "
                + "where e.donation_id=? and e.source='SEPAY'", Long.class, payment.donation().path("id").asLong())).isEqualTo(expected);
    }

    private Object delegate(InvocationOnMock call) throws Throwable {
        return mockingDetails(call.getMock()).getMockCreationSettings().getDefaultAnswer().answer(call);
    }

    private void meet(CyclicBarrier barrier) throws Exception {
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isTrue();
        backendPids.add(((Number) em.createNativeQuery("select pg_backend_pid()").getSingleResult()).intValue());
        barrier.await(10, TimeUnit.SECONDS);
    }

    private void race(Checked first, Checked second) throws Exception {
        var executor = Executors.newFixedThreadPool(2);
        try {
            var a = executor.submit(first::run);
            var b = executor.submit(second::run);
            assertThat(List.of(a.get(25, TimeUnit.SECONDS), b.get(25, TimeUnit.SECONDS))).containsExactly(200, 200);
        } finally {
            executor.shutdownNow();
            assertThat(executor.awaitTermination(10, TimeUnit.SECONDS)).isTrue();
        }
    }

    private void rejected(String state, Runnable work) {
        Throwable thrown = catchThrowable(work::run);
        assertThat(thrown).isNotNull();
        Throwable cause = thrown;
        while (cause != null && !(cause instanceof SQLException)) {
            cause = cause.getCause();
        }
        assertThat(cause).isInstanceOf(SQLException.class);
        assertThat(((SQLException) cause).getSQLState()).isEqualTo(state);
    }

    @FunctionalInterface
    private interface Checked {
        int run() throws Exception;
    }

    private record Payment(JsonNode donation, DonationPaymentIntent intent) {
    }
}
