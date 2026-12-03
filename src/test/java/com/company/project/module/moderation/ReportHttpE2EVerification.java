package com.company.project.module.moderation;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.donation.support.DonationBankPolicy;
import com.company.project.module.donation.support.DonationProofStore;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.model.ReportActionEvidence;
import com.company.project.module.moderation.support.ReportPolicy;
import com.company.project.module.moderation.support.UnapprovedReportPolicy;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.support.UnapprovedWebsiteSharingPolicy;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static com.company.project.module.moderation.ReportHttpRuntime.require;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Opt-in standalone curl test. Synthetic provenance/action declarations are NOT real verification. */
public final class ReportHttpE2EVerification {
    private static final String TEXT = "SYNTHETIC-REPORT-PRIVATE-TEXT";
    private static final String NOTE = "SYNTHETIC-REPORT-REVIEW-NOTE";
    private static final String TARGET_TEXT = "SYNTHETIC-REPORT-TARGET-BODY";
    private static final Set<String> RECEIPT = Set.of("id", "version", "status", "submittedAt", "updatedAt", "reviewAvailability", "outcomeCode");
    private final ConfigurableApplicationContext context;
    private final ObjectMapper json;
    private final JdbcTemplate jdbc;
    private final Path output;
    private final String origin;
    private final List<String> rows = new ArrayList<>();
    private final Set<String> routes = new HashSet<>();
    private final List<Snapshot> snapshots = new ArrayList<>();
    private final String phase;
    private int requests;
    private Account owner;
    private Account reporter;
    private Account other;
    private long clan;
    private long tree;

    private ReportHttpE2EVerification(ConfigurableApplicationContext context, Path output, String phase) {
        this.context = context;
        this.output = output;
        this.phase = phase;
        json = context.getBean(ObjectMapper.class);
        jdbc = context.getBean(JdbcTemplate.class);
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        require(port > 0 && port != 8080, "Existing backend port prohibited");
        origin = "http://127.0.0.1:" + port;
    }

    public static void main(String[] args) {
        try {
            String url = System.getenv("DB_URL");
            ReportHttpRuntime.Target target = ReportHttpRuntime.beforeSpring(url);
            ReportHttpE2EVerification original;
            State state;
            ReportHttpDatabaseVerification backup;
            try (ConfigurableApplicationContext context = start(target, true)) {
                original = new ReportHttpE2EVerification(context, target.output(), "REPORT-HTTP");
                state = original.run();
                backup = new ReportHttpDatabaseVerification(context.getBean(DataSource.class), target.output());
                backup.capture();
            }
            String restoredUrl = backup.restore(url);
            ReportHttpRuntime.Target restoredTarget = ReportHttpRuntime.beforeSpring(restoredUrl);
            ReportHttpE2EVerification restored;
            try (ConfigurableApplicationContext context = start(restoredTarget, true)) {
                backup.assertUnchanged(context.getBean(DataSource.class));
                restored = new ReportHttpE2EVerification(context, target.output(), "REPORT-RESTORE");
                restored.restore(state);
                backup.assertUnchanged(context.getBean(DataSource.class));
                backup.constraints(context.getBean(DataSource.class));
            }
            ReportHttpE2EVerification defaults;
            try (ConfigurableApplicationContext context = start(restoredTarget, false)) {
                backup.assertUnchanged(context.getBean(DataSource.class));
                defaults = new ReportHttpE2EVerification(context, target.output(), "REPORT-DEFAULT");
                defaults.defaults(state);
                backup.assertUnchanged(context.getBean(DataSource.class));
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("httpCases", original.rows.size());
            result.put("httpRequests", original.requests);
            result.put("routesCovered", original.routes.size());
            result.put("restoreHttpCases", restored.rows.size());
            result.put("restoreHttpRequests", restored.requests);
            result.put("defaultPolicyCases", defaults.rows.size());
            result.put("defaultPolicyRequests", defaults.requests);
            result.put("failures", 0);
            result.put("blocked", 0);
            result.put("syntheticProvenanceAndActionOnly", true);
            result.put("realIntakeEnabled", false);
            Files.writeString(target.output().resolve("report-http-summary.json"), original.json.writeValueAsString(result), StandardCharsets.UTF_8);
            System.out.println("REPORT HTTP SUMMARY " + original.json.writeValueAsString(result));
        } catch (Throwable failure) {
            // Do not print arbitrary exception text, request bodies, credentials, SQL or tokens.
            System.err.println("REPORT HTTP FAIL: " + failure.getClass().getSimpleName());
            if (failure instanceof SQLException sql && sql.getSQLState() != null && sql.getSQLState().matches("[A-Z0-9]{5}")) {
                System.err.println("REPORT SQLSTATE=" + sql.getSQLState());
            }
            for (StackTraceElement location : failure.getStackTrace()) {
                if (location.getClassName().startsWith("com.company.project.module.moderation.") && !"require".equals(location.getMethodName())) {
                    System.err.println("REPORT location=" + location.getFileName() + ":" + location.getLineNumber() + " method=" + location.getMethodName());
                    break;
                }
            }
            System.exit(1);
        }
    }

    private static ConfigurableApplicationContext start(ReportHttpRuntime.Target target, boolean synthetic) throws Exception {
        SpringApplicationBuilder builder = new SpringApplicationBuilder(VietLineageApplication.class, Providers.class);
        if (synthetic) {
            builder.sources(SyntheticReportPolicyConfiguration.class);
        }
        String profiles = "true".equals(System.getenv("DB_BASELINE_VERIFY")) ? "postgres,postgres-fresh-upgrade" : "postgres";
        ConfigurableApplicationContext context = builder.run("--spring.profiles.active=" + profiles,
                "--spring.datasource.url=" + target.url(), "--spring.datasource.username=" + target.user(), "--spring.datasource.password=",
                "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true", "--spring.flyway.baseline-on-migrate=false",
                "--spring.datasource.hikari.minimum-idle=0", "--app.event-reminders.enabled=false", "--management.health.mail.enabled=false",
                "--server.address=127.0.0.1", "--server.port=0", "--logging.level.root=WARN", "--logging.level.com.company.project=WARN",
                "--logging.level.org.springframework.boot.autoconfigure.security=ERROR");
        try {
            ReportHttpRuntime.attest(target, context.getBean(DataSource.class));
            require(context.getBean(WebsiteSharingPolicy.class) instanceof UnapprovedWebsiteSharingPolicy, "Real sharing must remain closed");
            require(synthetic || context.getBean(ReportPolicy.class) instanceof UnapprovedReportPolicy, "Real Report default policy required");
            System.out.println("REPORT runtime: PostgreSQL 16 / owned loopback / Hibernate validate / "
                    + (synthetic ? "SYNTHETIC TEST provenance only" : "UNAPPROVED DEFAULT policy"));
            return context;
        } catch (Throwable failure) {
            context.close();
            throw failure;
        }
    }

    private State run() throws Exception {
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        doAnswer(call -> { mailbox.put(call.getArgument(0), call.getArgument(1)); return null; })
                .when(context.getBean(MailService.class)).sendEmailVerificationOtp(anyString(), anyString());
        owner = account("OWNER", mailbox);
        reporter = account("REPORTER", mailbox);
        other = account("OTHER", mailbox);
        require(Set.of(owner.id(), reporter.id(), other.id()).size() == 3, "Distinct HTTP principals required");
        clan = id(setup(owner, "/api/v1/clans", Map.of("name", "Synthetic report clan", "code", "RP-" + UUID.randomUUID())));
        setup(owner, "/api/v1/clans/" + clan + "/members", Map.of("userId", reporter.id()));
        long otherClan = id(setup(other, "/api/v1/clans", Map.of("name", "Other synthetic report clan", "code", "RP-" + UUID.randomUUID())));
        tree = id(setup(owner, "/api/v1/family-trees", Map.of("clanId", clan, "name", "Synthetic report tree")));
        policy().reset(other.id());
        long member = member();
        Map<String, Object> initial = body(memberTarget(member));
        long primary = submit(reporter, initial);
        check("own-readable", reporter, "GET", own(primary), null, 200, this::ownContent);
        check("other-reporter-hidden", other, "GET", own(primary), null, 404, this::denied);
        check("member-queue-forbidden", reporter, "GET", base(), null, 403, this::denied);
        check("other-clan-queue-forbidden", other, "GET", base(), null, 403, this::denied);
        check("cross-clan-report-hidden", other, "GET", "/api/v1/clans/" + otherClan + "/reports/" + primary, null, 404, this::denied);
        check("outsider-submit-hidden", other, "POST", base(), body(memberTarget(member)), 404, this::denied);
        authMatrix(primary, initial);
        long before = count("select count(*) from reports");
        String valid = json.writeValueAsString(initial);
        for (String raw : List.of("[]", "null", valid + "{}", valid.replaceFirst("\\{", "{\"reporterId\":1,"),
                valid.replaceFirst("\\{", "{\"concernsOwner\":true,"))) {
            check("strict-json", reporter, "POST", base(), raw, 400, this::denied);
        }
        check("unsupported-target", reporter, "POST", base(), body(Map.of("type", "EVENT", "eventId", 1)), 400, this::denied);
        check("get-body-rejected", reporter, "GET", own(primary), Map.of("lookup", "private"), 400, this::denied);
        check("query-unknown", reporter, "GET", "/api/v1/reports/me?reporterId=1", null, 400, this::denied);
        check("query-duplicate", reporter, "GET", "/api/v1/reports/me?page=0&page=1", null, 400, this::denied);
        check("query-offset-bound", reporter, "GET", "/api/v1/reports/me?page=100001&size=100", null, 400, this::denied);
        check("wrong-content-type", reporter, "POST", base(), new WireBody(valid, "text/plain"), 415, this::denied);
        require(count("select count(*) from reports") == before, "Invalid input changed reports");
        check("same-key-replay", reporter, "POST", base(), initial, 200, data -> receipt(data, primary, "PENDING", 0));
        Map<String, Object> changed = new HashMap<>(initial);
        changed.put("description", TEXT + " changed");
        check("key-binding-mismatch", reporter, "POST", base(), changed, 409, data -> error(data, "REPORT_REQUEST_REUSED"));
        check("open-duplicate", reporter, "POST", base(), body(memberTarget(member)), 409, data -> error(data, "REPORT_ALREADY_OPEN"));
        check("owner-eligible-detail-synthetic", owner, "GET", managed(primary), null, 200, data -> require(data.has("review") && data.has("submittedContent"), "Eligible detail missing"));
        check("owner-history-submitted", owner, "GET", managed(primary) + "/history", null, 200, data -> history(data, 1));
        check("member-history-forbidden", reporter, "GET", managed(primary) + "/history", null, 403, this::denied);
        start(primary, 0);
        check("stale-start", owner, "POST", managed(primary) + "/start-review", versions(0, 0), 409, data -> error(data, "REPORT_VERSION_CONFLICT"));
        check("member-conclusion-forbidden", reporter, "POST", managed(primary) + "/conclusion", rejection(1, 0), 403, this::denied);
        check("unsupported-resolution", owner, "POST", managed(primary) + "/conclusion", resolution(1, 0), 400, data -> error(data, "REPORT_UNSUPPORTED_ACTION"));
        check("reject", owner, "POST", managed(primary) + "/conclusion", rejection(1, 0), 200, data -> receipt(data, primary, "REJECTED", 2));
        check("own-terminal-no-note", reporter, "GET", own(primary), null, 200, this::ownContent);
        check("owner-private-note", owner, "GET", managed(primary), null, 200, data -> require(NOTE.equals(data.at("/review/note").asText()), "Private review note missing"));
        check("history-no-free-text", owner, "GET", managed(primary) + "/history", null, 200, data -> history(data, 3));
        check("terminal-no-restart", owner, "POST", managed(primary) + "/start-review", versions(2, 0), 409, this::denied);
        check("terminal-replay-current", reporter, "POST", base(), initial, 200, data -> receipt(data, primary, "REJECTED", 2));
        Map<String, Object> pendingBody = body(memberTarget(member));
        long pending = submit(reporter, pendingBody);
        fourTargets();
        long resolved = syntheticResolution();
        unknownAndConflict();
        long reviewing = changedTarget();
        references();
        paging();
        require(count("select count(distinct status) from reports where record_origin='MVP'") == 4, "Four lifecycle states not retained");
        require(routes.size() == 8, "Report route coverage incomplete");
        remember("rejected-owner-private-note", owner, managed(primary));
        remember("rejected-reporter-private-detail", reporter, own(primary));
        remember("pending-detail", reporter, own(pending));
        remember("reviewing-stale-target-detail", owner, managed(reviewing));
        remember("synthetic-resolved-detail", owner, managed(resolved));
        remember("own-list", reporter, "/api/v1/reports/me?size=100");
        remember("owner-queue", owner, base() + "?size=100");
        remember("rejected-history", owner, managed(primary) + "/history");
        providers();
        write();
        return new State(owner, reporter, other, clan, tree, pending, member, Map.copyOf(pendingBody), List.copyOf(snapshots));
    }

    private void fourTargets() throws Exception {
        long second = member();
        long third = member();
        long edge = id(setup(owner, treeBase() + "/relationships", Map.of("fromMemberId", second, "toMemberId", third,
                "relationshipType", "SPOUSE", "episode", "1", "status", "ACCEPTED", "sourceNote", "Synthetic relationship evidence")));
        long edgeReport = submit(reporter, body(Map.of("type", "FAMILY_RELATIONSHIP", "treeId", tree, "relationshipId", edge)));
        check("relationship-own-content", reporter, "GET", own(edgeReport), null, 200, this::ownContent);
        String web = "/api/v1/clans/" + clan + "/website";
        setup(owner, web, Map.of("slug", "report-" + UUID.randomUUID(), "title", TARGET_TEXT, "description", TARGET_TEXT));
        raw(owner, "POST", web + "/publish", Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 200);
        Map<String, Object> siteBody = body(Map.of("type", "CLAN_WEBSITE"));
        long siteReport = submit(reporter, siteBody);
        String slug = "post-" + UUID.randomUUID();
        long post = id(setup(owner, web + "/posts", Map.of("slug", slug, "title", TARGET_TEXT, "content", TARGET_TEXT)));
        raw(owner, "POST", web + "/posts/" + post + "/publish", Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 200);
        Map<String, Object> postBody = body(Map.of("type", "POST", "postSlug", slug));
        long postReport = submit(reporter, postBody);
        for (long report : List.of(siteReport, postReport)) {
            check("published-owner-content", owner, "GET", managed(report), null, 200, this::managedContent);
            check("published-history-readable", owner, "GET", managed(report) + "/history", null, 200,
                    data -> history(data, 1));
        }
        raw(owner, "POST", web + "/posts/" + post + "/hide", Map.of("version", 1), 200);
        check("hidden-post-own-redacted", reporter, "GET", own(postReport), null, 200, this::receiptOnly);
        check("hidden-post-replay-redacted", reporter, "POST", base(), postBody, 200, this::receiptOnly);
        check("hidden-post-new-intake-denied", reporter, "POST", base(), body(Map.of("type", "POST", "postSlug", slug)), 404, this::denied);
        raw(owner, "POST", web + "/unpublish", Map.of("version", 1), 200);
        check("unpublished-site-replay-redacted", reporter, "POST", base(), siteBody, 200, this::receiptOnly);
        remember("hidden-post-restored-redaction", reporter, own(postReport));
        remember("unpublished-site-restored-redaction", reporter, own(siteReport));
        require(count("select count(distinct target_type) from reports where record_origin='MVP'") == 4, "Four typed targets missing");
    }

    private long syntheticResolution() throws Exception {
        long member = member();
        long report = submit(reporter, body(memberTarget(member)));
        start(report, 0);
        raw(owner, "PATCH", "/api/v1/family-members/" + member, Map.of("expectedVersion", 0, "biography", "Synthetic changed revision"), 200);
        policy().supportedAction = true;
        policy().action = new ReportActionEvidence("SYNTHETIC_TEST_ACTION", 77L, other.id(), clan, ReportTargetType.FAMILY_MEMBER, member, 0, 1);
        check("synthetic-action-chain-only", owner, "POST", managed(report) + "/conclusion", resolution(1, 1), 200,
                data -> receipt(data, report, "RESOLVED", 2));
        policy().supportedAction = false;
        policy().action = null;
        return report;
    }

    private void unknownAndConflict() throws Exception {
        policy().known = false;
        long unknown = submit(reporter, body(memberTarget(member())));
        policy().known = true;
        check("historical-unknown-content", owner, "GET", managed(unknown), null, 200, this::managedContent);
        check("unknown-review-allowed", owner, "POST", managed(unknown) + "/start-review", versions(0, 0), 200,
                data -> receipt(data, unknown, "REVIEWING", 1));
        Map<String, Object> concerned = body(memberTarget(member()));
        concerned.put("concernsOwner", true);
        long conflict = submit(reporter, concerned);
        check("concerned-owner-review", owner, "POST", managed(conflict) + "/start-review", versions(0, 0), 200,
                data -> receipt(data, conflict, "REVIEWING", 1));
        check("concerned-owner-content", owner, "GET", managed(conflict), null, 200, this::managedContent);
        long self = submit(owner, body(memberTarget(member())));
        check("self-report-readable-as-reporter", owner, "GET", own(self), null, 200, this::ownContent);
        check("self-report-review", owner, "POST", managed(self) + "/start-review", versions(0, 0), 200,
                data -> receipt(data, self, "REVIEWING", 1));
        check("self-management-content", owner, "GET", managed(self), null, 200, this::managedContent);
        remember("unknown-owner-redacted-after-restore", owner, managed(unknown));
        remember("owner-conflict-after-restore", owner, managed(conflict));
        remember("self-owner-redacted-after-restore", owner, managed(self));
    }

    private long changedTarget() throws Exception {
        long member = member();
        long report = submit(reporter, body(memberTarget(member)));
        start(report, 0);
        raw(owner, "PATCH", "/api/v1/family-members/" + member, Map.of("expectedVersion", 0, "biography", "Synthetic newer target"), 200);
        check("stale-target-version", owner, "POST", managed(report) + "/conclusion", rejection(1, 0), 409, data -> error(data, "REPORT_TARGET_CHANGED"));
        check("changed-target-cannot-reject-old-review", owner, "POST", managed(report) + "/conclusion", rejection(1, 1), 409, data -> error(data, "REPORT_TARGET_CHANGED"));
        require(count("select count(*) from report_histories where report_id=?", report) == 2, "Rejected command appended history");
        return report;
    }

    private void references() throws Exception {
        long archived = member();
        Map<String, Object> archiveBody = body(memberTarget(archived));
        long archiveReport = submit(reporter, archiveBody);
        raw(owner, "POST", treeBase() + "/members/" + archived + "/archive", Map.of("expectedVersion", 0), 200);
        redactedReference("archive", archived, archiveReport, archiveBody);
        long source = member();
        long destination = member();
        Map<String, Object> mergeBody = body(memberTarget(source));
        long mergedReport = submit(reporter, mergeBody);
        JsonNode preview = raw(owner, "GET", treeBase() + "/merge-preview?sourceMemberId=" + source + "&targetMemberId=" + destination, null, 200).path("data");
        raw(owner, "POST", treeBase() + "/merge", Map.of("sourceMemberId", source, "targetMemberId", destination,
                "expectedTreeVersion", preview.path("treeVersion").longValue(), "expectedSourceVersion", preview.at("/source/version").longValue(),
                "expectedTargetVersion", preview.at("/target/version").longValue()), 200);
        redactedReference("merge-no-redirect", source, mergedReport, mergeBody);
        require(count("select count(*) from reports where id=? and target_id=? and live_member_id=?", mergedReport, source, source) == 1,
                "Report canonical identity was redirected on merge");
        long heldMember = member();
        Map<String, Object> heldBody = body(memberTarget(heldMember));
        long heldReport = submit(reporter, heldBody);
        JsonNode privacy = setup(owner, treeBase() + "/privacy-requests", Map.of("memberId", heldMember, "reason", "Synthetic HTTP privacy removal"));
        String process = treeBase() + "/privacy-requests/" + id(privacy) + "/process";
        JsonNode held = raw(owner, "POST", process, privacy(privacy, false), 200).path("data");
        require("REQUIRES_MANUAL_REVIEW".equals(held.path("status").asText()), "Privacy hold not committed");
        redactedReference("privacy-hold", heldMember, heldReport, heldBody);
        JsonNode completed = raw(owner, "POST", process, privacy(held, true), 200).path("data");
        require("COMPLETED".equals(completed.path("status").asText()), "Privacy completion missing");
        redactedReference("privacy-completed", heldMember, heldReport, heldBody);
        require(count("select count(*) from reports where id=? and description=?", heldReport, TEXT) == 1,
                "Retained Report free text must not be misreported as scrubbed");
    }

    private void redactedReference(String label, long member, long report, Map<String, Object> request) throws Exception {
        check(label + "-own-receipt", reporter, "GET", own(report), null, 200, this::receiptOnly);
        check(label + "-owner-receipt", owner, "GET", managed(report), null, 200, this::receiptOnly);
        check(label + "-replay-redacted", reporter, "POST", base(), request, 200, this::receiptOnly);
        check(label + "-fresh-intake-denied", reporter, "POST", base(), body(memberTarget(member)), 404, this::denied);
        check(label + "-start-conflict", owner, "POST", managed(report) + "/start-review", versions(0, 0), 409, data -> error(data, "REPORT_TARGET_UNAVAILABLE"));
        check(label + "-history-hidden", owner, "GET", managed(report) + "/history", null, 404, this::denied);
        remember(label + "-restored-receipt", reporter, own(report));
    }

    private void paging() throws Exception {
        long total = count("select count(*) from reports where reporter_id=?", reporter.id());
        List<Long> actual = new ArrayList<>();
        for (int page = 0; page * 2 < total; page++) {
            check("own-stable-page", reporter, "GET", "/api/v1/reports/me?size=2&page=" + page, null, 200, data -> {
                page(data, total);
                data.path("content").forEach(item -> { receiptOnly(item); actual.add(id(item)); });
            });
        }
        List<Long> expected = jdbc.queryForList("select id from reports where reporter_id=? order by submitted_at desc,id desc", Long.class, reporter.id());
        require(actual.equals(expected) && new HashSet<>(actual).size() == actual.size(), "Paging missed or duplicated a receipt");
        long pending = count("select count(*) from reports where reporter_id=? and status='PENDING'", reporter.id());
        check("status-filter-count", reporter, "GET", "/api/v1/reports/me?status=PENDING&size=100", null, 200, data -> {
            page(data, pending);
            data.path("content").forEach(item -> require("PENDING".equals(item.path("status").asText()), "Status filter mismatch"));
        });
        long queue = count("select count(*) from reports where clan_id=?", clan);
        check("queue-count-and-redaction", owner, "GET", base() + "?size=100", null, 200, data -> {
            page(data, queue);
            data.path("content").forEach(item -> {
                keys(item, union(RECEIPT, Set.of("contentAvailable", "target", "reasonCode")));
                if (!item.path("contentAvailable").asBoolean()) {
                    require(!item.has("target") && !item.has("reasonCode"), "Blocked queue leaked target or reason");
                }
            });
            noSecrets(data);
        });
        check("other-own-list-empty", other, "GET", "/api/v1/reports/me", null, 200, data -> page(data, 0));
    }

    private void authMatrix(long report, Map<String, Object> initial) throws Exception {
        List<Route> checks = List.of(new Route("POST", base(), initial), new Route("GET", "/api/v1/reports/me", null),
                new Route("GET", own(report), null), new Route("GET", base(), null), new Route("GET", managed(report), null),
                new Route("GET", managed(report) + "/history", null), new Route("POST", managed(report) + "/start-review", versions(0, 0)),
                new Route("POST", managed(report) + "/conclusion", rejection(1, 0)));
        for (Route route : checks) {
            check("no-jwt", null, route.method(), route.path(), route.body(), 401, this::denied);
            check("invalid-jwt", new Account(0, "invalid.jwt", "unused"), route.method(), route.path(), route.body(), 401, this::denied);
            check("refresh-is-not-access", new Account(reporter.id(), reporter.refresh(), "unused"), route.method(), route.path(), route.body(), 401, this::denied);
        }
    }

    private void restore(State state) throws Exception {
        bind(state);
        policy().reset(other.id());
        for (Snapshot snapshot : state.snapshots()) {
            check(snapshot.label(), snapshot.caller(), "GET", snapshot.path(), null, 200,
                    data -> require(snapshot.data().equals(data), "Restored Report projection differs"));
        }
        check("restored-other-reporter-hidden", other, "GET", own(state.pending()), null, 404, this::denied);
        check("restored-member-queue-forbidden", reporter, "GET", base(), null, 403, this::denied);
        policy().keyAvailable = false;
        check("missing-historical-key-503", reporter, "POST", base(), state.pendingBody(), 503, data -> error(data, "REPORT_POLICY_UNAVAILABLE"));
        policy().keyAvailable = true;
        check("restored-key-replay-no-new-history", reporter, "POST", base(), state.pendingBody(), 200,
                data -> receipt(data, state.pending(), "PENDING", 0));
        providers();
        verifyNoInteractions(context.getBean(MailService.class));
        write();
    }

    private void defaults(State state) throws Exception {
        bind(state);
        require(context.getBean(ReportPolicy.class) instanceof UnapprovedReportPolicy, "Default policy replaced");
        check("new-intake-closed", reporter, "POST", base(), body(memberTarget(state.member())), 503, data -> error(data, "REPORT_POLICY_UNAVAILABLE"));
        check("historical-key-closed", reporter, "POST", base(), state.pendingBody(), 503, data -> error(data, "REPORT_POLICY_UNAVAILABLE"));
        check("default-own-receipt-still-readable", reporter, "GET", own(state.pending()), null, 200, this::ownContent);
        check("default-owner-detail", owner, "GET", managed(state.pending()), null, 200, this::managedContent);
        check("default-history", owner, "GET", managed(state.pending()) + "/history", null, 200,
                data -> history(data, 1));
        check("default-review", owner, "POST", managed(state.pending()) + "/start-review", versions(0, 0), 200,
                data -> receipt(data, state.pending(), "REVIEWING", 1));
        check("default-owner-queue", owner, "GET", base() + "?size=100", null, 200,
                data -> require(data.path("content").isArray(), "Default queue missing"));
        providers();
        verifyNoInteractions(context.getBean(MailService.class));
        write();
    }

    private void bind(State state) {
        owner = state.owner();
        reporter = state.reporter();
        other = state.other();
        clan = state.clan();
        tree = state.tree();
    }

    private Account account(String label, Map<String, String> mailbox) throws Exception {
        String email = "report-http-" + UUID.randomUUID() + "@example.test";
        String password = "Test-" + UUID.randomUUID() + "-Aa1!";
        JsonNode user = setup(null, "/api/v1/auth/register", Map.of("email", email, "password", password, "fullName", "Synthetic " + label));
        raw(null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 403);
        String otp = mailbox.remove(email);
        require(otp != null, "Mock email OTP missing");
        raw(null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), 200);
        JsonNode login = raw(null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 200).path("data");
        require(id(login.path("user")) == id(user), "Login identity mismatch");
        Account account = new Account(id(user), login.path("accessToken").asText(), login.path("refreshToken").asText());
        require(account.token().split("\\.").length == 3 && account.refresh().split("\\.").length == 3, "Login token missing");
        require(id(raw(account, "GET", "/api/v1/users/me", null, 200).path("data")) == account.id(), "JWT principal mismatch");
        System.out.println("REPORT LOGIN " + label + ": HTTP 200; verified distinct synthetic principal");
        return account;
    }

    private long member() throws Exception {
        return id(setup(owner, "/api/v1/family-members", Map.of("familyTreeId", tree, "fullName", TARGET_TEXT)));
    }

    private Map<String, Object> memberTarget(long member) {
        return Map.of("type", "FAMILY_MEMBER", "treeId", tree, "memberId", member);
    }

    private Map<String, Object> body(Map<String, Object> target) {
        String type = target.get("type").toString();
        String reason = "FAMILY_MEMBER".equals(type) ? "PROFILE_INACCURACY"
                : "FAMILY_RELATIONSHIP".equals(type) ? "RELATIONSHIP_INACCURACY" : "CONTENT_INACCURACY";
        return new LinkedHashMap<>(Map.of("requestId", UUID.randomUUID().toString(), "target", target,
                "reasonCode", reason, "description", TEXT, "concernsOwner", false));
    }

    private long submit(Account caller, Map<String, Object> body) throws Exception {
        return id(check("submit-receipt", caller, "POST", base(), body, 201, this::receiptOnly));
    }

    private void start(long report, long targetVersion) throws Exception {
        check("start-synthetic-context", owner, "POST", managed(report) + "/start-review", versions(0, targetVersion), 200,
                data -> receipt(data, report, "REVIEWING", 1));
    }

    private static Map<String, Object> versions(long version, long targetVersion) {
        return Map.of("expectedVersion", version, "expectedTargetVersion", targetVersion);
    }

    private static Map<String, Object> rejection(long version, long targetVersion) {
        return Map.of("expectedVersion", version, "expectedTargetVersion", targetVersion, "decision", "REJECTED",
                "outcomeCode", "INSUFFICIENT_INFORMATION", "note", NOTE);
    }

    private static Map<String, Object> resolution(long version, long targetVersion) {
        return Map.of("expectedVersion", version, "expectedTargetVersion", targetVersion, "decision", "RESOLVED",
                "outcomeCode", "ACTION_VERIFIED", "note", NOTE, "actionReference", Map.of("type", "SYNTHETIC_TEST_ACTION", "id", 77));
    }

    private static Map<String, Object> privacy(JsonNode request, boolean attest) {
        return Map.of("expectedVersion", request.path("version").longValue(), "expectedMemberVersion", request.path("memberVersion").longValue(),
                "externalCopiesHandled", attest, "confirmation", "REMOVE_DIRECT_IDENTIFIERS");
    }

    private void remember(String label, Account caller, String path) throws Exception {
        JsonNode data = check(label, caller, "GET", path, null, 200, this::noSecrets);
        snapshots.add(new Snapshot(label, caller, path, data.deepCopy()));
    }

    private JsonNode setup(Account caller, String path, Object body) throws Exception {
        return raw(caller, "POST", path, body, 201).path("data");
    }

    private JsonNode check(String label, Account caller, String method, String path, Object body, int expected, Consumer<JsonNode> assertion) throws Exception {
        try {
            JsonNode response = raw(caller, method, path, body, expected);
            JsonNode data = expected >= 400 ? response : response.path("data");
            assertion.accept(data);
            String row = phase + "-" + (rows.size() + 1) + " | " + label + " | expected=" + expected + " actual=" + expected + " | JSON+data+headers=PASS | PASS";
            rows.add(row);
            System.out.println(row);
            route(method, path);
            return data;
        } catch (Exception | AssertionError failure) {
            rows.add(phase + " | " + label + " | FAIL; sanitized HTTP diagnostic recorded separately");
            write();
            throw failure;
        }
    }

    private JsonNode raw(Account caller, String method, String path, Object body, int expected) throws Exception {
        Path directory = Files.createTempDirectory(output, "report-curl-");
        Path response = directory.resolve("response.json");
        Path request = directory.resolve("request.json");
        Path headers = directory.resolve("headers.txt");
        Process curl = null;
        try {
            List<String> command = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*", "--connect-timeout", "5", "--max-time", "20",
                    "-X", method, "-o", response.toString(), "-D", headers.toString(), "-w", "%{http_code}", "--config", "-"));
            if (body != null) {
                WireBody wire = body instanceof WireBody value ? value : new WireBody(body instanceof String value ? value : json.writeValueAsString(body), "application/json");
                Files.writeString(request, wire.text(), StandardCharsets.UTF_8);
                command.addAll(List.of("-H", "Content-Type: " + wire.type(), "--data-binary", "@" + request));
            }
            command.add(origin + path);
            curl = new ProcessBuilder(command).start();
            try (var stdin = curl.getOutputStream()) {
                if (caller != null) {
                    require(caller.token().matches("[A-Za-z0-9_.-]+"), "Unsafe authorization header");
                    stdin.write(("header = \"Authorization: Bearer " + caller.token() + "\"\n").getBytes(StandardCharsets.UTF_8));
                }
            }
            require(curl.waitFor(25, TimeUnit.SECONDS) && curl.exitValue() == 0, "curl transport failure");
            int actual = Integer.parseInt(new String(curl.getInputStream().readAllBytes(), StandardCharsets.US_ASCII));
            requests++;
            status(method, expected, actual, "UNPARSED");
            String text = Files.readString(response, StandardCharsets.UTF_8);
            JsonNode parsed = json.readTree(text);
            require(parsed != null && parsed.isObject(), "JSON envelope required");
            String code = parsed.path("errorCode").asText("NONE");
            status(method, expected, actual, code.matches("[A-Z_]{1,80}") ? code : "REDACTED");
            require(actual == expected, "Unexpected HTTP status");
            if (path.contains("/reports")) {
                String h = Files.readString(headers, StandardCharsets.UTF_8).toLowerCase(Locale.ROOT);
                require(h.contains("cache-control: no-store") && h.contains("referrer-policy: no-referrer"), "Privacy headers missing");
                require(parsed.path("status").asInt() == actual, "Report envelope mismatch");
            }
            return parsed;
        } finally {
            if (curl != null && curl.isAlive()) {
                curl.destroyForcibly();
                require(curl.waitFor(5, TimeUnit.SECONDS), "Owned curl failed to stop");
            }
            Files.deleteIfExists(request);
            Files.deleteIfExists(response);
            Files.deleteIfExists(headers);
            Files.deleteIfExists(directory);
        }
    }

    private void status(String method, int expected, int actual, String code) throws Exception {
        String diagnostic = phase + " HTTP method=" + method + " expected=" + expected + " actual=" + actual + " errorCode=" + code;
        Files.writeString(output.resolve("report-http-status.log"), diagnostic + System.lineSeparator(), StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        if (actual != expected) {
            System.err.println(diagnostic);
        }
    }

    private void ownContent(JsonNode data) {
        keys(data, union(RECEIPT, Set.of("submittedContent")));
        require(TEXT.equals(data.at("/submittedContent/description").asText()) && !data.has("review"), "Own submitted-content projection mismatch");
        keys(data.path("submittedContent"), Set.of("target", "reasonCode", "description", "concernsOwner"));
        require(!data.toString().contains(NOTE), "Reviewer note leaked to reporter");
        noSecrets(data);
    }

    private void managedContent(JsonNode data) {
        keys(data, union(RECEIPT, Set.of("submittedContent", "review")));
        require(TEXT.equals(data.at("/submittedContent/description").asText()), "Managed submitted-content projection mismatch");
        noSecrets(data);
    }

    private void receiptOnly(JsonNode data) {
        keys(data, RECEIPT);
        require(id(data) > 0 && data.path("version").isIntegralNumber() && data.path("submittedAt").isTextual()
                && data.path("updatedAt").isTextual() && data.path("reviewAvailability").isTextual(), "Receipt fields missing");
        require(!data.toString().contains(TEXT) && !data.toString().contains(NOTE), "Receipt leaked free text");
        noSecrets(data);
    }

    private void receipt(JsonNode data, long id, String status, long version) {
        receiptOnly(data);
        require(id(data) == id && status.equals(data.path("status").asText()) && data.path("version").longValue() == version, "Receipt state/version mismatch");
    }

    private void history(JsonNode data, int size) {
        require(data.isArray() && data.size() == size, "History count mismatch");
        data.forEach(item -> keys(item, Set.of("id", "eventType", "reportVersion", "actorId", "occurredAt", "fromStatus", "toStatus",
                "observedTargetVersion", "outcomeCode", "reviewedTargetVersion", "currentTargetVersion", "actionKind", "actionId")));
        require(!data.toString().contains(TEXT) && !data.toString().contains(NOTE), "History leaked free text");
        noSecrets(data);
    }

    private void noSecrets(JsonNode data) {
        String text = data.toString();
        for (String forbidden : List.of("email", "phone", "password", "accessToken", "refreshToken", "Fingerprint", "fingerprint", "Digest", "secret", TARGET_TEXT, "@example.test")) {
            require(!text.contains(forbidden), "Private target or credential field leaked");
        }
    }

    private void denied(JsonNode data) {
        require(!data.has("data") && !data.toString().contains(TEXT) && !data.toString().contains(NOTE)
                && !data.toString().contains("constraint"), "Denied response leaked content");
        noSecrets(data);
    }

    private void error(JsonNode data, String code) {
        denied(data);
        require(code.equals(data.path("errorCode").asText()), "Error code mismatch");
    }

    private static void keys(JsonNode data, Set<String> allowed) {
        require(data.isObject(), "Object projection required");
        data.fieldNames().forEachRemaining(key -> require(allowed.contains(key), "Unexpected projection field"));
    }

    private static Set<String> union(Set<String> left, Set<String> right) {
        Set<String> result = new HashSet<>(left);
        result.addAll(right);
        return result;
    }

    private static void page(JsonNode data, long count) {
        require(data.path("content").isArray() && data.path("totalElements").asLong(-1) == count, "Page/count mismatch");
    }

    private void route(String method, String path) {
        if (!path.contains("/reports")) {
            return;
        }
        String normalized = path.split("\\?", 2)[0].replaceAll("/clans/[0-9]+", "/clans/{clanId}")
                .replaceAll("/reports/me/[0-9]+", "/reports/me/{reportId}").replaceAll("/reports/[0-9]+", "/reports/{reportId}");
        routes.add(method + " " + normalized);
    }

    private void write() throws Exception {
        Files.write(output.resolve(phase.toLowerCase(Locale.ROOT) + "-results.txt"), rows, StandardCharsets.UTF_8);
        if (phase.equals("REPORT-HTTP")) {
            Files.write(output.resolve("report-route-coverage.txt"), routes.stream().sorted().toList(), StandardCharsets.UTF_8);
        }
    }

    private void providers() {
        verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class), context.getBean(StorageService.class),
                context.getBean(EvidenceFileStorage.class), context.getBean(DonationBankPolicy.class), context.getBean(DonationProofStore.class));
    }

    private long count(String sql, Object... args) {
        Long count = jdbc.queryForObject(sql, Long.class, args);
        require(count != null, "Database count missing");
        return count;
    }

    private SyntheticReportPolicyConfiguration.SyntheticPolicy policy() {
        return context.getBean(SyntheticReportPolicyConfiguration.SyntheticPolicy.class);
    }

    private String base() { return "/api/v1/clans/" + clan + "/reports"; }
    private String treeBase() { return "/api/v1/family-trees/" + tree; }
    private String managed(long report) { return base() + "/" + report; }
    private static String own(long report) { return "/api/v1/reports/me/" + report; }
    private static long id(JsonNode data) {
        require(data.path("id").asLong() > 0, "Identifier missing");
        return data.path("id").longValue();
    }

    private record Account(long id, String token, String refresh) {
        @Override
        public String toString() { return "Synthetic Report account [REDACTED]"; }
    }
    private record WireBody(String text, String type) { }
    private record Route(String method, String path, Object body) { }
    private record Snapshot(String label, Account caller, String path, JsonNode data) { }
    private record State(Account owner, Account reporter, Account other, long clan, long tree, long pending, long member,
            Map<String, Object> pendingBody, List<Snapshot> snapshots) {
        @Override
        public String toString() { return "Synthetic Report restore state [REDACTED]"; }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Providers {
        @Bean
        @Primary
        MailService reportHttpMail() { return mock(MailService.class); }

        @Bean
        @Primary
        TwilioVerifyClient reportHttpTwilio() { return mock(TwilioVerifyClient.class); }

        @Bean
        @Primary
        GoongMapsService reportHttpGoong() { return mock(GoongMapsService.class); }

        @Bean
        @Primary
        StorageService reportHttpStorage() { return mock(StorageService.class); }

        @Bean
        @Primary
        EvidenceFileStorage reportHttpEvidence() { return mock(EvidenceFileStorage.class); }

        @Bean
        @Primary
        DonationBankPolicy reportHttpBank() { return mock(DonationBankPolicy.class); }

        @Bean
        @Primary
        DonationProofStore reportHttpProof() { return mock(DonationProofStore.class); }
    }
}
