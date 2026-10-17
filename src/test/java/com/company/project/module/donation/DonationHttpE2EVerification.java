package com.company.project.module.donation;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.support.DonationBankPolicy;
import com.company.project.module.donation.support.DonationProofStore;
import com.company.project.module.donation.support.UnapprovedDonationBankPolicy;
import com.company.project.module.donation.support.UnavailableDonationProofStore;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.WebsiteHttpE2EVerification;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/** Opt-in real Tomcat/curl process. No production provider or existing database is permitted. */
public final class DonationHttpE2EVerification {
    private static final String BANK_TIME = "2026-01-01T12:00:00";
    private static final String MARKER = "SYNTHETIC-DONATION-PRIVATE";
    private static final String ACCOUNT_NUMBER = "000000-FAKE-NOT-A-BANK-ACCOUNT";
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final ConfigurableApplicationContext context;
    private final String origin;
    private final List<ReadSnapshot> snapshots = new ArrayList<>();
    private final AtomicInteger uploadCalls = new AtomicInteger();
    private final AtomicInteger sealCalls = new AtomicInteger();
    private final AtomicInteger downloadCalls = new AtomicInteger();
    private int passed;
    private int requests;
    private String phase = "DON-HTTP";
    private long clan;
    private Account owner;
    private Account donor;
    private Account observer;

    private DonationHttpE2EVerification(ConfigurableApplicationContext context) {
        this.context = context;
        json = context.getBean(ObjectMapper.class);
        jdbc = context.getBean(JdbcTemplate.class);
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        require(port != 8080, "Existing backend port is prohibited");
        origin = "http://127.0.0.1:" + port;
    }

    public static void main(String[] args) {
        try {
            require("true".equals(System.getenv("DONATION_HTTP_E2E")), "Explicit opt-in required");
            String url = System.getenv("DB_URL");
            require(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/"
                    + "donation01f_[a-f0-9]{32}_http"), "Dedicated database required");
            require("vl_donation01f".equals(System.getenv("DB_USER")), "Dedicated test role required");
            Path output = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
            require(output.startsWith(Path.of(System.getenv("TEMP")).toRealPath())
                    && output.getFileName().toString().startsWith("vietlineage-donation01f-"), "Owned TEMP output required");
            DonationHttpE2EVerification original;
            RestoreState state;
            DonationBackupVerification backup;
            WebsiteHttpE2EVerification website = null;
            WebsiteHttpE2EVerification.State websiteState = null;
            try (ConfigurableApplicationContext context = start(url)) {
                runtime(context, url, output);
                original = new DonationHttpE2EVerification(context);
                state = original.run();
                if ("true".equals(System.getenv("WEBSITE_HTTP_E2E"))) {
                    website = new WebsiteHttpE2EVerification(context);
                    websiteState = website.run();
                }
                backup = new DonationBackupVerification(context.getBean(DataSource.class), output);
                backup.capture();
            }
            String restoredUrl = backup.restore(url);
            DonationHttpE2EVerification restored;
            WebsiteHttpE2EVerification restoredWebsite = null;
            try (ConfigurableApplicationContext context = start(restoredUrl)) {
                runtime(context, restoredUrl, output);
                backup.assertRestored(context.getBean(DataSource.class));
                restored = new DonationHttpE2EVerification(context);
                restored.restoreReads(state);
                backup.assertRestored(context.getBean(DataSource.class));
                backup.constraintProbes(context.getBean(DataSource.class));
                if (websiteState != null) {
                    restoredWebsite = new WebsiteHttpE2EVerification(context);
                    restoredWebsite.restoreReads(websiteState);
                    backup.assertRestoredAfterWebsiteReads(context.getBean(DataSource.class));
                }
                verifyNoInteractions(context.getBean(MailService.class));
            }
            if (websiteState != null) {
                try (ConfigurableApplicationContext context = start(restoredUrl, false)) {
                    runtime(context, restoredUrl, output);
                    WebsiteHttpE2EVerification defaults = new WebsiteHttpE2EVerification(context);
                    defaults.defaultPolicy(websiteState);
                    website.summary(websiteState, restoredWebsite, defaults);
                    verifyNoInteractions(context.getBean(MailService.class));
                }
            }
            Map<String, Object> totals = Map.of("httpCases", original.passed, "httpRequests", original.requests,
                    "restoreHttpCases", restored.passed, "restoreHttpRequests", restored.requests,
                    "failures", 0, "blocked", 0, "uploadObservations", original.uploadCalls.get(),
                    "sealObservations", original.sealCalls.get(), "downloadObservations", original.downloadCalls.get());
            Files.writeString(output.resolve("http-summary.json"), original.json.writeValueAsString(totals), StandardCharsets.UTF_8);
            System.out.println("DONATION HTTP SUMMARY " + original.json.writeValueAsString(totals));
        } catch (Throwable failure) {
            // Never print arbitrary exceptions, bodies, JWTs, OTPs or credential values.
            System.err.println("DONATION HTTP E2E FAIL: " + failure.getClass().getSimpleName());
            if (failure instanceof VerificationFailure verification) {
                System.err.println("Verification assertion: " + verification.getMessage());
            }
            if (failure instanceof SQLException sql) {
                String state = sql.getSQLState();
                System.err.println("Database error SQLSTATE=" + (state != null && state.matches("[A-Z0-9]{5}") ? state : "UNKNOWN"));
            }
            for (StackTraceElement location : failure.getStackTrace()) {
                if (location.getClassName().startsWith("com.company.project.module.donation.") && !"require".equals(location.getMethodName())) {
                    System.err.println("Verification location: " + location.getFileName() + ":" + location.getLineNumber()
                            + " method=" + location.getMethodName());
                    break;
                }
            }
            System.exit(1);
        }
    }

    private static ConfigurableApplicationContext start(String url) {
        return start(url, "true".equals(System.getenv("WEBSITE_HTTP_E2E")));
    }

    private static ConfigurableApplicationContext start(String url, boolean testSharing) {
        String profiles = "true".equals(System.getenv("DB_BASELINE_VERIFY")) ? "postgres,postgres-fresh-upgrade" : "postgres";
        SpringApplicationBuilder builder = new SpringApplicationBuilder(VietLineageApplication.class, Providers.class);
        if (testSharing) {
            builder.sources(WebsiteHttpE2EVerification.Providers.class);
        }
        return builder.run(
                "--spring.profiles.active=" + profiles, "--spring.datasource.url=" + url,
                "--spring.datasource.username=vl_donation01f", "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true",
                "--spring.flyway.baseline-on-migrate=false", "--spring.datasource.hikari.minimum-idle=0",
                "--app.event-reminders.enabled=false", "--management.health.mail.enabled=false",
                "--server.address=127.0.0.1", "--server.port=0", "--logging.level.root=WARN",
                "--logging.level.com.company.project=WARN", "--logging.level.org.springframework.boot.autoconfigure.security=ERROR");
    }

    private static void runtime(ConfigurableApplicationContext context, String url, Path output) throws Exception {
        try (Connection c = context.getBean(DataSource.class).getConnection(); var s = c.createStatement()) {
            require("PostgreSQL".equals(c.getMetaData().getDatabaseProductName()) && url.equals(c.getMetaData().getURL()),
                    "Effective JDBC mismatch");
            try (var rows = s.executeQuery("select current_setting('server_version_num')::integer,current_setting('data_directory')")) {
                require(rows.next() && rows.getInt(1) >= 160000 && rows.getInt(1) < 170000, "PostgreSQL 16 required");
                require(Path.of(rows.getString(2)).toRealPath().equals(output.resolve("pgdata").toRealPath()),
                        "Existing cluster prohibited");
            }
            System.out.println("DONATION HTTP runtime: postgres / PostgreSQL " + c.getMetaData().getDatabaseProductVersion()
                    + "; Hibernate validate; owned loopback server");
        }
    }

    private RestoreState run() throws Exception {
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        MailService mail = context.getBean(MailService.class);
        doAnswer(call -> {
            mailbox.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(mail).sendEmailVerificationOtp(anyString(), anyString());
        configureProofStore();
        owner = account("OWNER", mailbox);
        donor = account("DONOR", mailbox);
        observer = account("OTHER_MEMBER", mailbox);
        require(owner.id() != donor.id() && donor.id() != observer.id() && owner.id() != observer.id(),
                "Distinct authenticated users required");
        clan = id(setup(owner, "/api/v1/clans", Map.of("name", "Synthetic donation clan", "code", "DF-" + UUID.randomUUID())));
        setup(owner, clanPath() + "/members", Map.of("userId", donor.id()));
        setup(owner, clanPath() + "/members", Map.of("userId", observer.id()));
        setup(observer, "/api/v1/clans", Map.of("name", "Other synthetic clan", "code", "DF-" + UUID.randomUUID()));
        String accounts = clanPath() + "/fund-accounts";
        check("no-jwt", null, "GET", accounts, null, null, 401, this::denied);
        check("invalid-jwt", new Account(0, "invalid.jwt"), "GET", accounts, null, null, 401, this::denied);
        check("member-create-account-denied", donor, "POST", accounts,
                Map.of("bankSource", "FAKE-TEST-ONLY", "accountNumber", ACCOUNT_NUMBER, "holderName", MARKER), 403, this::denied);
        JsonNode fund = check("create-account", owner, "POST", accounts,
                Map.of("bankSource", "FAKE-TEST-ONLY", "accountNumber", ACCOUNT_NUMBER, "holderName", MARKER, "enabled", true), 201,
                data -> require(ACCOUNT_NUMBER.equals(data.path("accountNumber").asText())
                        && "OWNER_DECLARED_NOT_BANK_VERIFIED".equals(data.path("verificationBasis").asText()), "Account declaration mismatch"));
        check("member-account-list-denied", donor, "GET", accounts, null, 403, this::denied);
        check("owner-account-list", owner, "GET", accounts, null, 200, data -> page(data, 1));
        long oldSnapshot = fund.path("snapshotId").asLong();
        fund = check("append-account-snapshot", owner, "PATCH", accounts + "/" + id(fund),
                Map.of("expectedVersion", 0, "holderName", MARKER + "-updated"), 200, data -> {
                    require(data.path("version").asLong() == 1 && data.path("snapshotId").asLong() != oldSnapshot, "Snapshot not appended");
                    require(ACCOUNT_NUMBER.equals(data.path("accountNumber").asText()), "Identity changed");
                });
        JsonNode campaign = draft(fund, null);
        String cp = campaignPath(campaign);
        check("member-draft-hidden", donor, "GET", cp, null, 404, this::denied);
        campaign = check("patch-draft", owner, "PATCH", cp, Map.of("expectedVersion", 0, "purpose", MARKER + "-purpose"), 200,
                data -> campaign(data, "DRAFT", 1));
        campaign = open(campaign);
        check("member-open-campaign", donor, "GET", cp, null, 200, data -> {
            campaign(data, "OPEN", 2);
            require(!data.toString().contains(ACCOUNT_NUMBER) && !data.has("holderName"), "Campaign leaked bank destination");
        });
        check("member-campaign-page", donor, "GET", campaignsPath() + "?page=0&size=1", null, 200, data -> {
            page(data, 1);
            require(data.path("content").size() == 1 && id(data.path("content").get(0)) == Long.parseLong(cp.substring(cp.lastIndexOf('/') + 1)), "Wrong page");
        });
        ObjectNode claim = claim(campaign, 100);
        String createKey = UUID.randomUUID().toString();
        String intake = cp + "/donations";
        check("missing-idempotency", donor, "POST", intake, claim, null, 400, this::denied);
        check("duplicate-json", donor, "POST", intake, "{\"amount\":100,\"amount\":200}", 400, this::denied);
        check("coerced-money", donor, "POST", intake, claim.deepCopy().put("amount", "100"), 400, this::denied);
        check("client-authority-field", donor, "POST", intake, claim.deepCopy().put("donorId", owner.id()), 400, this::denied);
        JsonNode created = check("create-claim-not-receipt", donor, "POST", intake, claim, createKey, 201,
                data -> amounts(data.path("donation"), "PENDING", 0, 0, 0, 0));
        JsonNode d = created.path("donation");
        long donation = id(d);
        JsonNode retry = check("create-exact-replay", donor, "POST", intake, claim, createKey, 201,
                data -> require(data.equals(created), "Replay changed response"));
        require(retry.equals(created) && count("donation_commands") == 1 && count("donations") == 1, "Replay duplicated database rows");
        check("create-conflicting-replay", donor, "POST", intake, claim.deepCopy().put("amount", 101), createKey, 409, this::denied);
        check("own-detail", donor, "GET", dp(d), null, 200, data -> privateFinance(data));
        check("other-member-detail-denied", observer, "GET", dp(d), null, 404, this::denied);
        for (String suffix : List.of("/history", "/issues", "/refund-requests")) {
            check("other-member-private-collection" + suffix, observer, "GET", dp(d) + suffix, null, 404, this::denied);
        }
        check("own-history-page", donor, "GET", "/api/v1/donations/me?size=1", null, 200, data -> page(data, 1));
        check("member-ledger-denied", donor, "GET", clanPath() + "/donations", null, 403, this::denied);
        check("owner-ledger", owner, "GET", clanPath() + "/donations", null, 200, data -> page(data, 1));
        check("private-transfer-instructions", donor, "GET", dp(d) + "/transfer-instructions", null, 200,
                data -> require(ACCOUNT_NUMBER.equals(data.path("accountNumber").asText())
                        && "OWNER_DECLARED_NOT_BANK_VERIFIED".equals(data.path("verificationBasis").asText()), "Frozen destination mismatch"));
        check("other-member-instructions-denied", observer, "GET", dp(d) + "/transfer-instructions", null, 404, this::denied);
        JsonNode receipt = proof(donor, d, "DONOR_RECEIPT", null);
        check("donor-receipt-download", donor, "GET", dp(d) + "/receipts/" + id(receipt) + "/download", null, 200, this::signed);
        check("owner-receipt-download", owner, "GET", dp(d) + "/receipts/" + id(receipt) + "/download", null, 200, this::signed);
        check("other-member-receipt-denied", observer, "GET", dp(d) + "/receipts/" + id(receipt) + "/download", null, 404, this::denied);
        require(count("donation_bank_transactions") == 0, "Receipt upload pretended to receive money");
        JsonNode reviewProof = proof(owner, d, "REVIEW", null);
        check("donor-owner-proof-denied", donor, "GET", dp(d) + "/proofs/" + id(reviewProof) + "/download", null, 403, this::denied);
        check("owner-proof-download", owner, "GET", dp(d) + "/proofs/" + id(reviewProof) + "/download", null, 200, this::signed);
        String reference = "000FAKE-RECEIPT-" + UUID.randomUUID();
        ObjectNode review = bank(d, 100, reviewProof, reference).put("decision", "CONFIRM_RECEIPT");
        check("donor-review-denied", donor, "POST", dp(d) + "/reviews", review, 403, this::denied);
        String reviewKey = UUID.randomUUID().toString();
        JsonNode confirmed = check("confirm-receipt", owner, "POST", dp(d) + "/reviews", review, reviewKey, 200, data -> {
            amounts(data.path("donation"), "SUCCESS", 100, 0, 0, 0);
            require(!data.at("/entry/selfReviewed").asBoolean(), "Wrong self-review flag");
        });
        d = confirmed.path("donation");
        check("confirm-exact-replay", owner, "POST", dp(d) + "/reviews", review, reviewKey, 200,
                data -> require(data.equals(confirmed), "Review replay mismatch"));
        check("stale-new-review", owner, "POST", dp(d) + "/reviews", review, 409, this::denied);
        fullRefund(d);
        JsonNode refunded = read(donor, dp(d));
        check("fully-refunded-gross-retained", donor, "GET", cp + "/summary", null, 200,
                data -> summary(data, 100, 100, 0, 0, 0, 0));
        issuesAndRejectedClaim(campaign);
        mismatchAndCorrection(campaign);
        ownerSelfReview(campaign);
        cancelledAllocation(fund);
        heldEvent(fund);
        defaultProviderGuards(campaign, refunded);
        notificationChecks();
        captureReads(donation, cp);
        JsonNode replayBeforeBackup = check("old-create-replay-current-state", donor, "POST", intake, claim, createKey, 201, data -> {
            amounts(data.path("donation"), "REFUNDED", 100, 100, 0, 0);
            require(data.at("/entry/id").asLong() == created.at("/entry/id").asLong(), "Replay lost original entry");
        });
        verify(mail, times(3)).sendEmailVerificationOtp(anyString(), anyString());
        verifyNoMoreInteractions(mail);
        forbiddenProviders();
        require(uploadCalls.get() > 0 && uploadCalls.get() == sealCalls.get() && downloadCalls.get() > 0, "Proof observations missing");
        System.out.println("PROVIDERS PASS: mocked mail/bank/proof only; shared storage/Twilio/Goong/evidence zero calls");
        return new RestoreState(owner, donor, observer, clan, List.copyOf(snapshots), intake, claim.deepCopy(), createKey, replayBeforeBackup);
    }

    private void fullRefund(JsonNode d) throws Exception {
        JsonNode request = refund(d, 80);
        d = request.path("donation");
        long rid = request.at("/entry/refundRequestId").asLong();
        d = approve(d, rid, 80).path("donation");
        JsonNode proof = proof(owner, d, "REFUND_TRANSFER", rid);
        d = check("partial-refund", owner, "POST", dp(d) + "/refund-requests/" + rid + "/transfers",
                bank(d, 30, proof, "000FAKE-REFUND-1").put("expectedRequestVersion", 1), 200,
                data -> amounts(data.path("donation"), "SUCCESS", 100, 30, 50, 0)).path("donation");
        check("release-requires-attestation", owner, "POST", dp(d) + "/refund-requests/" + rid + "/release",
                command(d).put("expectedRequestVersion", 2).put("noOutstandingTransfer", false), 400, this::denied);
        d = check("release-untransferred-only", owner, "POST", dp(d) + "/refund-requests/" + rid + "/release",
                command(d).put("expectedRequestVersion", 2).put("noOutstandingTransfer", true), 200,
                data -> amounts(data.path("donation"), "SUCCESS", 100, 30, 0, 0)).path("donation");
        check("partial-release-keeps-history", donor, "GET", dp(d) + "/refund-requests", null, 200, data -> {
            page(data, 1);
            JsonNode row = data.at("/content/0");
            require("PARTIALLY_RELEASED".equals(row.path("status").asText()), "Wrong release state");
            money(row, "completedAmount", 30);
            money(row, "releasedAmount", 50);
        });
        JsonNode second = refund(d, 70);
        d = second.path("donation");
        long secondId = second.at("/entry/refundRequestId").asLong();
        d = approve(d, secondId, 70).path("donation");
        proof = proof(owner, d, "REFUND_TRANSFER", secondId);
        d = check("full-refund", owner, "POST", dp(d) + "/refund-requests/" + secondId + "/transfers",
                bank(d, 70, proof, "000FAKE-REFUND-2").put("expectedRequestVersion", 1), 200, data -> {
                    amounts(data.path("donation"), "REFUNDED", 100, 100, 0, 0);
                    require("FULL".equals(data.at("/donation/refundState").asText()), "Wrong full refund state");
                }).path("donation");
        check("over-refund-denied", donor, "POST", dp(d) + "/refund-requests", command(d).put("amount", 1), 409, this::denied);
    }

    private void issuesAndRejectedClaim(JsonNode campaign) throws Exception {
        JsonNode d = pending(donor, campaign, 50);
        JsonNode issue = check("open-issue", donor, "POST", dp(d) + "/issues", command(d), 200,
                data -> require("OPEN".equals(data.at("/entry/issueState").asText()), "Missing issue state"));
        long root = id(issue.path("entry"));
        d = check("issue-under-review", owner, "POST", dp(d) + "/issues/" + root + "/review",
                command(issue.path("donation")).put("state", "UNDER_REVIEW"), 200, data -> privateFinance(data)).path("donation");
        d = check("issue-resolved", owner, "POST", dp(d) + "/issues/" + root + "/review",
                command(d).put("state", "RESOLVED"), 200, data -> privateFinance(data)).path("donation");
        check("issues-latest-state", donor, "GET", dp(d) + "/issues", null, 200,
                data -> require("RESOLVED".equals(data.at("/content/0/issueState").asText()), "Issue state not persisted"));
        check("reject-claim-not-refund", owner, "POST", dp(d) + "/reviews", command(d).put("decision", "REJECT_CLAIM"), 200,
                data -> amounts(data.path("donation"), "FAILED", 0, 0, 0, 0));
    }

    private void mismatchAndCorrection(JsonNode campaign) throws Exception {
        JsonNode d = pending(donor, campaign, 100);
        JsonNode proof = proof(owner, d, "REVIEW", null);
        String ref = "000FAKE-MISMATCH";
        check("mismatch-without-consent-denied", owner, "POST", dp(d) + "/reviews",
                bank(d, 120, proof, ref).put("decision", "CONFIRM_RECEIPT"), 409, this::denied);
        JsonNode consent = check("donor-specific-amount-consent", donor, "POST", dp(d) + "/amount-consents",
                command(d).put("amount", 120).put("bankReference", ref).put("bankOccurredAt", BANK_TIME), 200, this::privateFinance);
        d = check("consented-mismatch-confirmation", owner, "POST", dp(d) + "/reviews",
                bank(consent.path("donation"), 120, proof, ref).put("decision", "CONFIRM_RECEIPT")
                        .put("mismatchConsentId", id(consent.path("entry"))), 200,
                data -> amounts(data.path("donation"), "SUCCESS", 120, 0, 0, 0)).path("donation");
        proof = proof(owner, d, "ADJUSTMENT", null);
        consent = check("fresh-correction-consent", donor, "POST", dp(d) + "/amount-consents",
                command(d).put("amount", 110).put("bankReference", ref).put("bankOccurredAt", BANK_TIME), 200, this::privateFinance);
        d = check("correction-not-second-receipt", owner, "POST", dp(d) + "/adjustments",
                command(consent.path("donation")).put("correctedAmount", 110).put("proofId", id(proof))
                        .put("mismatchConsentId", id(consent.path("entry"))), 200,
                data -> amounts(data.path("donation"), "SUCCESS", 110, 0, 0, 0)).path("donation");
        require(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=?", Long.class, id(d)) == 1,
                "Correction created another bank receipt");
        JsonNode request = refund(d, 20);
        long rid = request.at("/entry/refundRequestId").asLong();
        d = check("withdraw-request", donor, "POST", dp(d) + "/refund-requests/" + rid + "/withdraw",
                command(request.path("donation")).put("expectedRequestVersion", 0), 200, this::privateFinance).path("donation");
        request = refund(d, 20);
        rid = request.at("/entry/refundRequestId").asLong();
        check("reject-refund-request", owner, "POST", dp(d) + "/refund-requests/" + rid + "/review",
                command(request.path("donation")).put("expectedRequestVersion", 0).put("decision", "REJECT"), 200, this::privateFinance);
    }

    private void ownerSelfReview(JsonNode campaign) throws Exception {
        JsonNode d = pending(owner, campaign, 10);
        JsonNode proof = proof(owner, d, "REVIEW", null);
        check("owner-self-review-labelled", owner, "POST", dp(d) + "/reviews",
                bank(d, 10, proof, "000FAKE-SELF").put("decision", "CONFIRM_RECEIPT"), 200,
                data -> require(data.at("/entry/selfReviewed").asBoolean(), "Self review flag absent"));
    }

    private void cancelledAllocation(JsonNode fund) throws Exception {
        JsonNode source = open(draft(fund, null));
        JsonNode target = open(draft(fund, null));
        JsonNode d = pending(donor, source, 100);
        JsonNode proof = proof(owner, d, "REVIEW", null);
        d = check("allocation-source-receipt", owner, "POST", dp(d) + "/reviews",
                bank(d, 100, proof, "000FAKE-ALLOCATION").put("decision", "CONFIRM_RECEIPT"), 200, this::privateFinance).path("donation");
        JsonNode stopped = check("cancel-campaign-stop-only", owner, "POST", campaignPath(source) + "/cancel",
                Map.of("expectedVersion", source.path("version").asLong(), "reason", MARKER), 200, this::stopped);
        check("cancelled-new-intake-denied", donor, "POST", campaignPath(source) + "/donations", claim(source, 1), 409, this::denied);
        ObjectNode allocation = command(d).put("choice", "CHANGE_PURPOSE").put("amount", 60).put("targetCampaignId", id(target))
                .put("expectedCampaignVersion", stopped.path("version").asLong()).put("expectedTargetCampaignVersion", target.path("version").asLong());
        check("owner-cannot-consent-for-donor", owner, "POST", dp(d) + "/disposition-consents", allocation, 403, this::denied);
        d = check("donor-specific-purpose-consent", donor, "POST", dp(d) + "/disposition-consents", allocation, 200,
                data -> amounts(data.path("donation"), "SUCCESS", 100, 0, 0, 60)).path("donation");
        check("target-allocation-not-bank-income", donor, "GET", campaignPath(target) + "/summary", null, 200,
                data -> summary(data, 0, 0, 0, 0, 60, 60));
        check("donor-refund-choice-not-transfer", donor, "POST", dp(d) + "/disposition-consents", command(d).put("choice", "REFUND"), 200,
                data -> amounts(data.path("donation"), "SUCCESS", 100, 0, 0, 60));
        check("close-target-stop-only", owner, "POST", campaignPath(target) + "/close",
                Map.of("expectedVersion", target.path("version").asLong()), 200, this::stopped);
    }

    private void heldEvent(JsonNode fund) throws Exception {
        long tree = id(setup(owner, "/api/v1/family-trees", Map.of("clanId", clan, "name", "Synthetic tree")));
        long member = id(setup(owner, "/api/v1/family-members", Map.of("familyTreeId", tree, "fullName", "Synthetic profile")));
        String events = clanPath() + "/events";
        JsonNode event = setup(owner, events, Map.of("name", MARKER, "startTime", "2026-11-01T12:00:00", "relatedMemberId", member));
        raw(owner, "POST", events + "/" + id(event) + "/publish", Map.of("expectedVersion", 0), null, 200);
        JsonNode c = open(draft(fund, id(event)));
        JsonNode d = pending(donor, c, 25);
        String privacyBase = "/api/v1/family-trees/" + tree + "/privacy-requests";
        JsonNode privacy = setup(owner, privacyBase, Map.of("memberId", member, "reason", MARKER));
        raw(owner, "POST", privacyBase + "/" + id(privacy) + "/process", Map.of("expectedVersion", privacy.path("version").asLong(),
                "expectedMemberVersion", privacy.path("memberVersion").asLong(), "externalCopiesHandled", false,
                "confirmation", "REMOVE_DIRECT_IDENTIFIERS"), null, 200);
        check("held-campaign-hidden", owner, "GET", campaignPath(c), null, 404, this::denied);
        check("held-instructions-denied", donor, "GET", dp(d) + "/transfer-instructions", null, 409, this::denied);
        check("stop-held-campaign-minimal", owner, "POST", campaignPath(c) + "/cancel",
                Map.of("expectedVersion", c.path("version").asLong(), "reason", MARKER), 200, this::stopped);
        check("held-private-finance-no-event", donor, "GET", dp(d), null, 200, this::privateFinance);
        check("held-count-filtered", donor, "GET", campaignsPath(), null, 200, data -> page(data, 3));
    }

    private void defaultProviderGuards(JsonNode campaign, JsonNode d) throws Exception {
        DonationBankPolicy policy = context.getBean(DonationBankPolicy.class);
        UnapprovedDonationBankPolicy unapproved = context.getBean(UnapprovedDonationBankPolicy.class);
        long before = count("donations");
        doAnswer(call -> {
            unapproved.requireSource(call.getArgument(0));
            return null;
        }).when(policy).requireSource(any(FundAccountIdentity.class));
        check("production-bank-policy-fail-closed", donor, "POST", campaignPath(campaign) + "/donations", claim(campaign, 1), 409,
                body -> error(body, "DONATION_BANK_POLICY_UNAPPROVED"));
        require(count("donations") == before, "Unapproved policy created donation");
        DonationProofStore store = context.getBean(DonationProofStore.class);
        UnavailableDonationProofStore unavailable = context.getBean(UnavailableDonationProofStore.class);
        doAnswer(call -> unavailable.available()).when(store).available();
        long tickets = count("donation_proof_uploads");
        check("production-proof-store-fail-closed", donor, "POST", dp(d) + "/receipt-uploads",
                Map.of("expectedVersion", d.path("version").asLong(), "mime", "image/png", "sizeBytes", 100), 503,
                body -> error(body, "DONATION_PROOF_UNAVAILABLE"));
        require(count("donation_proof_uploads") == tickets, "Unavailable store created ticket");
    }

    private void captureReads(long donation, String cp) throws Exception {
        for (String path : List.of("/api/v1/donations/" + donation, "/api/v1/donations/" + donation + "/history",
                "/api/v1/donations/" + donation + "/refund-requests", "/api/v1/donations/" + donation + "/issues",
                "/api/v1/donations/me", cp + "/summary", campaignsPath())) {
            snapshots.add(new ReadSnapshot(donor, path, read(donor, path)));
        }
        for (String path : List.of(clanPath() + "/donations", clanPath() + "/fund-accounts")) {
            snapshots.add(new ReadSnapshot(owner, path, read(owner, path)));
        }
        for (Account caller : List.of(owner, donor)) {
            for (String path : List.of("/api/v1/donations/notifications?size=100", "/api/v1/donations/notifications/unread-count")) {
                snapshots.add(new ReadSnapshot(caller, path, read(caller, path)));
            }
        }
    }

    private void notificationChecks() throws Exception {
        String inbox = "/api/v1/donations/notifications";
        JsonNode ownerPage = check("notification-owner-inbox", owner, "GET", inbox + "?size=100", null, 200, this::noticePage);
        require(ownerPage.path("totalElements").asLong() > 0, "Missing owner notifications");
        check("notification-donor-inbox", donor, "GET", inbox + "?size=100", null, 200, data -> {
            noticePage(data);
            require(data.path("totalElements").asLong() > 0, "Missing donor notifications");
            require(data.path("content").findValuesAsText("kind").contains("REFUND_TRANSFER"), "Refund notice missing");
            require(data.path("content").findValuesAsText("kind").contains("CAMPAIGN_CANCELLED"), "Cancellation notice missing");
        });
        check("notification-member-empty-inbox", observer, "GET", inbox, null, 200, data -> page(data, 0));
        check("notification-member-unread-zero", observer, "GET", inbox + "/unread-count", null, 200,
                data -> require(data.isIntegralNumber() && data.asLong() == 0, "Foreign unread count leaked"));
        JsonNode before = check("notification-owner-unread", owner, "GET", inbox + "/unread-count", null, 200,
                data -> require(data.asLong() == ownerPage.path("totalElements").asLong(), "Unread count mismatch"));
        long id = id(ownerPage.at("/content/0"));
        check("notification-foreign-read-denied", observer, "POST", inbox + "/" + id + "/read", null, 404, this::denied);
        check("notification-read", owner, "POST", inbox + "/" + id + "/read", null, 204,
                data -> require(data.isMissingNode(), "Read must return no content"));
        check("notification-read-idempotent", owner, "POST", inbox + "/" + id + "/read", null, 204,
                data -> require(data.isMissingNode(), "Replay read must return no content"));
        check("notification-unread-decrement-once", owner, "GET", inbox + "/unread-count", null, 200,
                data -> require(data.asLong() == before.asLong() - 1, "Read changed unread count twice"));
        check("notification-read-state", owner, "GET", inbox + "?size=100", null, 200, data -> {
            noticePage(data);
            require("READ".equals(data.at("/content/0/status").asText()), "Read state not persisted");
        });
        check("notification-no-jwt", null, "GET", inbox, null, 401, this::denied);
        check("notification-query-recipient-denied", owner, "GET", inbox + "?userId=1", null, 400, this::denied);
        check("notification-read-body-denied", owner, "POST", inbox + "/" + id + "/read", Map.of("status", "READ"), 400, this::denied);
    }

    private void noticePage(JsonNode page) {
        require(page.isObject() && page.path("content").isArray(), "Invalid notification page");
        String text = page.toString();
        for (String forbidden : List.of(MARKER, ACCOUNT_NUMBER, "amount", "bank", "reason", "proof", "email", "phone",
                "eventId", "memberId", "location", "campaignId", "sourceKey", "recipientId")) {
            require(!text.contains(forbidden), "Notification exposed private financial/reference data");
        }
        for (JsonNode row : page.path("content")) {
            require(row.size() == 6 && id(row) > 0 && row.path("donationId").asLong() > 0
                    && "Donation update".equals(row.path("title").asText()) && !row.path("createdAt").asText().isEmpty()
                    && List.of("SENT", "READ").contains(row.path("status").asText()), "Invalid notification row");
        }
    }

    private void restoreReads(RestoreState state) throws Exception {
        phase = "RESTORE-HTTP";
        owner = state.owner();
        donor = state.donor();
        observer = state.observer();
        clan = state.clan();
        for (ReadSnapshot snapshot : state.snapshots()) {
            check("restored-read-" + passed, snapshot.caller(), "GET", snapshot.path(), null, 200,
                    data -> require(data.equals(snapshot.data()), "Restored projection/history differs"));
        }
        check("restored-idempotent-current-state", donor, "POST", state.createPath(), state.claim(), state.createKey(), 201,
                data -> require(data.equals(state.replay()), "Restored command replay changed"));
        long id = id(state.replay().path("donation"));
        check("restored-cross-user-denied", observer, "GET", "/api/v1/donations/" + id, null, 404, this::denied);
        check("restored-member-ledger-denied", donor, "GET", clanPath() + "/donations", null, 403, this::denied);
        forbiddenProviders();
    }

    private void configureProofStore() {
        DonationProofStore store = context.getBean(DonationProofStore.class);
        doAnswer(call -> {
            require(!TransactionSynchronizationManager.isActualTransactionActive(), "Upload inside transaction");
            require(committedProof("select count(*) from donation_proof_uploads where pending_key=? and state='PENDING'",
                    call.getArgument(0)) == 1, "Reservation not committed before upload");
            uploadCalls.incrementAndGet();
            return new PrivateMediaFileResponse("https://synthetic.invalid/upload", "PUT", Instant.now().plusSeconds(240), Map.of());
        }).when(store).upload(anyString(), anyString(), anyLong());
        doAnswer(call -> {
            require(!TransactionSynchronizationManager.isActualTransactionActive(), "Seal inside transaction");
            require(committedProof("select count(*) from donation_proof_uploads where sealed_key=? and state='VERIFYING' and claim_token is not null",
                    call.getArgument(1)) == 1, "Claim not committed before seal");
            sealCalls.incrementAndGet();
            return call.getArgument(1);
        }).when(store).seal(anyString(), anyString(), anyString(), anyLong());
        doAnswer(call -> {
            require(!TransactionSynchronizationManager.isActualTransactionActive(), "Download inside transaction");
            downloadCalls.incrementAndGet();
            return new PrivateMediaFileResponse("https://synthetic.invalid/download", "GET", Instant.now().plusSeconds(50), Map.of());
        }).when(store).download(anyString());
    }

    private long committedProof(String sql, String key) throws SQLException {
        String url = context.getEnvironment().getProperty("spring.datasource.url");
        require(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_http"),
                "Dedicated proof observer database required");
        // A brand-new physical connection cannot reuse a managed reservation/claim connection.
        try (Connection c = DriverManager.getConnection(url, "vl_donation01f", ""); var query = c.prepareStatement(sql)) {
            require(c.getAutoCommit(), "Proof observer must not join a managed transaction");
            query.setString(1, key);
            try (var rows = query.executeQuery()) {
                require(rows.next(), "Proof observer count missing");
                return rows.getLong(1);
            }
        }
    }

    private Account account(String label, Map<String, String> mailbox) throws Exception {
        String email = "donation-http-" + UUID.randomUUID() + "@example.test";
        String password = "Test-" + UUID.randomUUID() + "-Aa1!";
        JsonNode user = setup(null, "/api/v1/auth/register", Map.of("email", email, "password", password, "fullName", "Synthetic " + label));
        check("unverified-login-" + label, null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password),
                null, 403, this::denied);
        String otp = mailbox.remove(email);
        require(otp != null, "Mock mailbox missed verification code");
        raw(null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), null, 200);
        JsonNode login = raw(null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), null, 200).path("data");
        require(id(login.path("user")) == id(user) && !login.path("accessToken").asText().isEmpty(), "Login principal mismatch");
        Account account = new Account(id(user), login.path("accessToken").asText());
        require(id(read(account, "/api/v1/users/me")) == account.id(), "Authenticated principal mismatch");
        System.out.println("LOGIN " + label + ": HTTP 200; verified distinct test principal");
        return account;
    }

    private JsonNode draft(JsonNode fund, Long event) throws Exception {
        ObjectNode body = json.createObjectNode().put("name", MARKER).put("purpose", MARKER).put("cancellationRules", MARKER)
                .put("supportContact", MARKER).put("fundAccountId", id(fund)).put("expectedFundAccountVersion", fund.path("version").asLong())
                .put("opensAt", "2026-01-01T00:00:00").put("closesAt", "2099-01-01T00:00:00");
        if (event != null) {
            body.put("eventId", event);
        }
        return check("create-draft-campaign", owner, "POST", campaignsPath(), body, 201, data -> campaign(data, "DRAFT", 0));
    }

    private JsonNode open(JsonNode c) throws Exception {
        long next = c.path("version").asLong() + 1;
        return check("open-campaign", owner, "POST", campaignPath(c) + "/open", Map.of("expectedVersion", c.path("version").asLong()), 200,
                data -> campaign(data, "OPEN", next));
    }

    private JsonNode pending(Account who, JsonNode campaign, int amount) throws Exception {
        return check("create-additional-claim", who, "POST", campaignPath(campaign) + "/donations", claim(campaign, amount), 201,
                data -> amounts(data.path("donation"), "PENDING", 0, 0, 0, 0)).path("donation");
    }

    private JsonNode proof(Account who, JsonNode d, String purpose, Long request) throws Exception {
        boolean receipt = "DONOR_RECEIPT".equals(purpose);
        String path = dp(d) + (receipt ? "/receipt-uploads" : "/proof-uploads");
        ObjectNode body = json.createObjectNode().put("expectedVersion", d.path("version").asLong()).put("mime", "image/png").put("sizeBytes", 100);
        if (!receipt) {
            body.put("purpose", purpose);
        }
        if (request != null) {
            body.put("refundRequestId", request);
        }
        JsonNode ticket = check("reserve-" + purpose, who, "POST", path, body, 201, this::signed);
        long ticketId = ticket.path("ticketId").asLong();
        require(ticketId > 0, "Missing proof ticket");
        JsonNode finalized = check("finalize-" + purpose, who, "POST", path + "/" + ticketId + "/finalize",
                Map.of("expectedVersion", d.path("version").asLong()), 200,
                data -> require(id(data) > 0 && purpose.equals(data.path("purpose").asText()) && !data.has("url"), "Bad proof metadata"));
        check("finalize-replay-" + purpose, who, "POST", path + "/" + ticketId + "/finalize",
                Map.of("expectedVersion", d.path("version").asLong()), 200,
                data -> require(data.equals(finalized), "Finalize replay replaced proof"));
        return finalized;
    }

    private JsonNode refund(JsonNode d, int amount) throws Exception {
        return check("request-refund-not-reservation", donor, "POST", dp(d) + "/refund-requests", command(d).put("amount", amount), 200,
                data -> require(data.at("/entry/refundRequestId").asLong() > 0, "Missing refund request"));
    }

    private JsonNode approve(JsonNode d, long rid, int amount) throws Exception {
        return check("approve-refund-reservation", owner, "POST", dp(d) + "/refund-requests/" + rid + "/review",
                command(d).put("expectedRequestVersion", 0).put("decision", "APPROVE").put("amount", amount), 200, data -> {
                    money(data.path("donation"), "reservedRefundAmount", amount);
                    privateFinance(data);
                });
    }

    private ObjectNode claim(JsonNode c, int amount) {
        return json.createObjectNode().put("amount", amount).put("currency", "VND").put("message", MARKER)
                .put("expectedCampaignVersion", c.path("version").asLong()).put("expectedFundAccountVersion", c.path("fundAccountVersion").asLong());
    }

    private ObjectNode command(JsonNode d) {
        return json.createObjectNode().put("expectedVersion", d.path("version").asLong()).put("reason", MARKER);
    }

    private ObjectNode bank(JsonNode d, int amount, JsonNode proof, String reference) {
        return command(d).put("amount", amount).put("proofId", id(proof)).put("bankReference", reference).put("bankOccurredAt", BANK_TIME);
    }

    private JsonNode setup(Account caller, String path, Object body) throws Exception {
        return raw(caller, "POST", path, body, null, 201).path("data");
    }

    private JsonNode read(Account caller, String path) throws Exception {
        return raw(caller, "GET", path, null, null, 200).path("data");
    }

    private JsonNode check(String label, Account who, String method, String path, Object body, int expected,
            Consumer<JsonNode> assertion) throws Exception {
        return check(label, who, method, path, body, body == null ? null : UUID.randomUUID().toString(), expected, assertion);
    }

    private JsonNode check(String label, Account who, String method, String path, Object body, String key, int expected,
            Consumer<JsonNode> assertion) throws Exception {
        try {
            JsonNode response = raw(who, method, path, body, key, expected);
            JsonNode data = expected < 400 ? response.path("data") : response;
            assertion.accept(data);
            passed++;
            System.out.println(phase + "-" + String.format("%03d", passed) + " | " + label + " | expected=" + expected
                    + " actual=" + expected + " | data=PASS | PASS");
            return data;
        } catch (Exception | AssertionError failure) {
            System.err.println("DON-HTTP case " + label + " | FAIL; sensitive diagnostics suppressed");
            throw failure;
        }
    }

    private JsonNode raw(Account caller, String method, String path, Object body, String key, int expected) throws Exception {
        Path directory = Files.createTempDirectory(Path.of(System.getenv("DONATION01F_OUTPUT")), "curl-");
        Path response = directory.resolve("response.json");
        Path request = directory.resolve("request.json");
        Path headers = directory.resolve("headers.txt");
        Process curl = null;
        try {
            List<String> command = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*", "--connect-timeout", "5", "--max-time", "20",
                    "-X", method, "-o", response.toString(), "-D", headers.toString(), "-w", "%{http_code}", "--config", "-"));
            if (body != null) {
                Files.writeString(request, body instanceof String text ? text : json.writeValueAsString(body), StandardCharsets.UTF_8);
                command.addAll(List.of("-H", "Content-Type: application/json", "--data-binary", "@" + request));
            }
            command.add(origin + path);
            curl = new ProcessBuilder(command).start();
            try (var input = curl.getOutputStream()) {
                if (caller != null) {
                    input.write(("header = \"Authorization: Bearer " + caller.token() + "\"\n").getBytes(StandardCharsets.UTF_8));
                }
                if (key != null) {
                    require(key.matches("[A-Za-z0-9._:-]{1,128}"), "Unsafe idempotency key");
                    input.write(("header = \"Idempotency-Key: " + key + "\"\n").getBytes(StandardCharsets.UTF_8));
                }
            }
            require(curl.waitFor(25, TimeUnit.SECONDS) && curl.exitValue() == 0, "curl transport failure");
            int actual = Integer.parseInt(new String(curl.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            requests++;
            String raw = Files.readString(response, StandardCharsets.UTF_8);
            if (actual == 204 && expected == 204) {
                require(raw.isEmpty(), "204 response must be empty");
                require(Files.readString(headers).toLowerCase(Locale.ROOT).contains("no-store"), "Missing no-store header");
                return json.createObjectNode();
            }
            JsonNode parsed = json.readTree(raw);
            require(parsed != null && parsed.isObject(), "Expected JSON object");
            if (actual != expected) {
                String code = parsed.path("errorCode").asText("NONE");
                System.err.println("HTTP mismatch: expected=" + expected + " actual=" + actual + " errorCode="
                        + (code.matches("[A-Z_]{1,80}") ? code : "REDACTED"));
            }
            require(actual == expected, "Unexpected HTTP status");
            // Legacy Clan endpoints use body.status=200 with HTTP 201. Donation must be exact.
            if (path.contains("donation") || path.contains("fund-accounts")) {
                require(parsed.path("status").intValue() == actual, "Donation envelope mismatch");
                if (actual != 401) {
                    require(Files.readString(headers).toLowerCase(Locale.ROOT).contains("no-store"), "Missing no-store header");
                }
            }
            return parsed;
        } finally {
            if (curl != null && curl.isAlive()) {
                curl.destroyForcibly();
                curl.waitFor(5, TimeUnit.SECONDS);
            }
            // HTTP status and parsed JSON are checked before deleting private request/response artifacts.
            Files.deleteIfExists(request);
            Files.deleteIfExists(response);
            Files.deleteIfExists(headers);
            Files.deleteIfExists(directory);
        }
    }

    private void privateFinance(JsonNode data) {
        String text = data.toString();
        require(data.isObject() && !text.contains("email") && !text.contains("phone") && !text.contains("passwordHash")
                && !text.contains("accessToken") && !text.contains("bankReference") && !text.contains(ACCOUNT_NUMBER)
                && !text.contains("sealedKey") && !text.contains("pendingKey") && !text.contains("eventId")
                && !text.contains("memberId") && !text.contains("locationId"), "Private finance exposed unrelated data");
    }

    private void denied(JsonNode body) {
        String text = body.toString();
        require(!body.has("data") && !text.contains(MARKER) && !text.contains(ACCOUNT_NUMBER) && !text.contains("email")
                && !text.contains("phone") && !text.contains("passwordHash") && !text.contains("accessToken")
                && !text.contains("private/donation") && !text.contains("synthetic.invalid") && !text.contains("constraint"), "Denied response leaked private data");
    }

    private void error(JsonNode body, String code) {
        denied(body);
        require(code.equals(body.path("errorCode").asText()), "Unexpected error code");
    }

    private void signed(JsonNode data) {
        require(data.path("url").asText().startsWith("https://synthetic.invalid/") && data.has("expiresAt")
                && ("PUT".equals(data.path("httpMethod").asText()) || "GET".equals(data.path("httpMethod").asText())), "Mock signed response invalid");
        require(!data.toString().contains("private/donation") && !data.has("claimToken"), "Internal proof metadata exposed");
    }

    private void stopped(JsonNode data) {
        require(data.isObject() && id(data) > 0 && data.path("version").asLong() > 0
                && ("CLOSED".equals(data.path("status").asText()) || "CANCELLED".equals(data.path("status").asText())), "Stop acknowledgement invalid");
        data.fields().forEachRemaining(field -> require(field.getValue().isNull() || List.of("id", "clanId", "version", "status", "closedAt", "cancelledAt")
                .contains(field.getKey()), "Stop exposed campaign content"));
        require(!data.toString().contains(MARKER), "Held campaign content exposed");
    }

    private void campaign(JsonNode data, String status, long version) {
        require(id(data) > 0 && status.equals(data.path("status").asText()) && data.path("version").asLong() == version,
                "Campaign lifecycle mismatch");
    }

    private void amounts(JsonNode data, String status, int confirmed, int refunded, int reserved, int allocated) {
        privateFinance(data);
        require(status.equals(data.path("status").asText()) && id(data) > 0, "Donation lifecycle mismatch");
        money(data, "confirmedAmount", confirmed);
        money(data, "refundedAmount", refunded);
        money(data, "reservedRefundAmount", reserved);
        money(data, "allocatedAmount", allocated);
    }

    private void summary(JsonNode data, int gross, int refund, int reserved, int out, int in, int purpose) {
        privateFinance(data);
        money(data, "originalReceived", gross);
        money(data, "completedRefund", refund);
        money(data, "refundReserved", reserved);
        money(data, "allocationOut", out);
        money(data, "allocationIn", in);
        money(data, "netRecordedReceived", gross - refund);
        money(data, "purposeRecordedAmount", purpose);
    }

    private void page(JsonNode data, int total) {
        require(data.path("content").isArray() && data.path("totalElements").isIntegralNumber()
                && data.path("totalElements").asInt() == total, "Paging/count mismatch");
    }

    private static void money(JsonNode data, String field, int amount) {
        require(data.path(field).isNumber() && data.path(field).decimalValue().intValueExact() == amount, "Money projection mismatch");
    }

    private static long id(JsonNode data) {
        require(data.path("id").isIntegralNumber() && data.path("id").asLong() > 0, "Missing identifier");
        return data.path("id").asLong();
    }

    private long count(String table) {
        require(List.of("donations", "donation_commands", "donation_bank_transactions", "donation_proof_uploads").contains(table), "Unexpected test table");
        return jdbc.queryForObject("select count(*) from " + table, Long.class);
    }

    private void forbiddenProviders() {
        verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class),
                context.getBean(StorageService.class), context.getBean(EvidenceFileStorage.class));
    }

    private String clanPath() { return "/api/v1/clans/" + clan; }
    private String campaignsPath() { return clanPath() + "/donation-campaigns"; }
    private String campaignPath(JsonNode c) { return campaignsPath() + "/" + id(c); }
    private String dp(JsonNode d) { return "/api/v1/donations/" + id(d); }

    static void require(boolean condition, String message) {
        if (!condition) {
            throw new VerificationFailure(message);
        }
    }

    private static final class VerificationFailure extends AssertionError {
        private VerificationFailure(String message) {
            super(message);
        }
    }

    private record Account(long id, String token) { }
    private record ReadSnapshot(Account caller, String path, JsonNode data) { }
    private record RestoreState(Account owner, Account donor, Account observer, long clan, List<ReadSnapshot> snapshots,
            String createPath, ObjectNode claim, String createKey, JsonNode replay) { }

    @TestConfiguration(proxyBeanMethods = false)
    static class Providers {
        @Bean
        @Primary
        MailService donationHttpMail() { return mock(MailService.class); }

        @Bean
        @Primary
        TwilioVerifyClient donationHttpTwilio() { return mock(TwilioVerifyClient.class); }

        @Bean
        @Primary
        GoongMapsService donationHttpGoong() { return mock(GoongMapsService.class); }

        @Bean
        @Primary
        StorageService donationHttpStorage() { return mock(StorageService.class); }

        @Bean
        @Primary
        EvidenceFileStorage donationHttpEvidence() { return mock(EvidenceFileStorage.class); }

        @Bean
        @Primary
        DonationProofStore donationHttpProof() {
            DonationProofStore store = mock(DonationProofStore.class);
            doAnswer(call -> true).when(store).available();
            return store;
        }

        @Bean
        @Primary
        DonationBankPolicy donationHttpBank() {
            DonationBankPolicy policy = mock(DonationBankPolicy.class);
            doAnswer(call -> {
                FundAccountIdentity account = call.getArgument(0);
                require("FAKE-TEST-ONLY".equals(account.getBankSource()), "Non-test bank source prohibited");
                return null;
            }).when(policy).requireSource(any(FundAccountIdentity.class));
            doAnswer(call -> {
                policy.requireSource(call.getArgument(0));
                return new DonationBankPolicy.BankKey("FAKE_TEST_ONLY", "NOT_A_REAL_BANK_POLICY");
            }).when(policy).identify(any(FundAccountIdentity.class), anyString(), anyString(), any(LocalDateTime.class));
            return policy;
        }
    }
}
