package com.company.project.module.event;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.notification.service.ReminderWorker;
import com.company.project.module.notification.repository.EventReminderJobRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.ZoneId;
import java.time.LocalDateTime;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

/** Opt-in standalone Java process: real Tomcat/curl, fake providers, dedicated PostgreSQL only. */
public final class EventHttpE2EVerification {
    private static final String START = "2026-11-15T09:00:00";
    private static final String MARKER = "SYNTHETIC-EVENT-HTTP-PRIVATE";
    private static final Set<String> DETAIL_FIELDS = Set.of("id", "clanId", "organizerId", "name",
            "description", "type", "status", "startTime", "endTime", "relatedMemberId", "relatedTreeId",
            "locationId", "version", "createdAt", "updatedAt", "timeZone");
    private final ObjectMapper json;
    private final EventRepository events;
    private final String origin;
    private int passed;
    private int requests;

    private EventHttpE2EVerification(ConfigurableApplicationContext context) {
        json = context.getBean(ObjectMapper.class);
        events = context.getBean(EventRepository.class);
        int port = ((ServletWebServerApplicationContext) context).getWebServer().getPort();
        origin = "http://127.0.0.1:" + port;
    }

    public static void main(String[] args) {
        try {
            require("true".equals(System.getenv("EVENT_HTTP_E2E")), "Explicit opt-in required");
            String url = System.getenv("DB_URL");
            require(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15436/"
                    + "genealogy_event01b_event01e_[a-z0-9_]+$"), "Dedicated test database required");
            try (ConfigurableApplicationContext context = new SpringApplicationBuilder(
                    VietLineageApplication.class, Providers.class).run(
                    "--spring.profiles.active=postgres", "--spring.datasource.url=" + url,
                    "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true",
                    "--app.event-reminders.enabled=false",
                    "--server.address=127.0.0.1", "--server.port=0",
                    "--logging.level.root=WARN", "--logging.level.com.company.project=WARN",
                    "--logging.level.org.springframework.boot.autoconfigure.security=ERROR")) {
                try (Connection connection = context.getBean(DataSource.class).getConnection()) {
                    require("PostgreSQL".equals(connection.getMetaData().getDatabaseProductName()),
                            "Real PostgreSQL required");
                    require(url.equals(connection.getMetaData().getURL()), "Effective JDBC mismatch");
                    System.out.println("HTTP runtime: postgres / PostgreSQL "
                            + connection.getMetaData().getDatabaseProductVersion());
                }
                new EventHttpE2EVerification(context).run(context);
            }
        } catch (Throwable failure) {
            // Never print arbitrary exception messages, HTTP bodies, JWTs, OTPs or credentials.
            System.err.println("HTTP E2E FAIL: " + failure.getClass().getSimpleName());
            System.exit(1);
        }
    }

    private void run(ConfigurableApplicationContext context) throws Exception {
        MailService mail = context.getBean(MailService.class);
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        doAnswer(call -> {
            mailbox.put(call.getArgument(0), call.getArgument(1));
            return null;
        }).when(mail).sendEmailVerificationOtp(anyString(), anyString());
        Account owner = account("OWNER", mailbox);
        Account reader = account("MEMBER", mailbox);
        Account outsider = account("OUTSIDER", mailbox);
        require(owner.id() != reader.id() && owner.id() != outsider.id()
                && reader.id() != outsider.id(), "Distinct authenticated test users required");
        long clan = setup(owner, "/api/v1/clans", Map.of("name", "Synthetic HTTP clan",
                "code", "HTTP-" + UUID.randomUUID())).path("id").longValue();
        setup(owner, "/api/v1/clans/" + clan + "/members", Map.of("userId", reader.id()));
        long tree = setup(owner, "/api/v1/family-trees", Map.of("clanId", clan,
                "name", "Synthetic HTTP tree")).path("id").longValue();
        long source = setup(owner, "/api/v1/family-members", Map.of("familyTreeId", tree,
                "fullName", "Synthetic source")).path("id").longValue();
        long target = setup(owner, "/api/v1/family-members", Map.of("familyTreeId", tree,
                "fullName", "Synthetic target")).path("id").longValue();
        String locationBase = "/api/v1/clans/" + clan + "/locations";
        long location = setup(owner, locationBase, Map.of("name", "Synthetic location",
                "visibility", "MEMBERS_ONLY")).path("id").longValue();
        long otherClan = setup(outsider, "/api/v1/clans", Map.of("name", "Other synthetic clan",
                "code", "HTTP-" + UUID.randomUUID()))
                .path("id").longValue();
        long otherLocation = setup(outsider, "/api/v1/clans/" + otherClan + "/locations",
                Map.of("name", "Other synthetic location")).path("id").longValue();
        String base = "/api/v1/clans/" + clan + "/events";

        test("no-jwt", null, "GET", base, null, 401, this::denied);
        test("invalid-jwt", new Account(0, "invalid.jwt"), "GET", base, null, 401, this::denied);
        JsonNode draft = test("create-undated", owner, "POST", base, Map.of("name", MARKER), 201,
                body -> detail(body, "DRAFT", 0)).path("data");
        long first = draft.path("id").longValue();
        String path = base + "/" + first;
        test("member-draft-detail", reader, "GET", path, null, 404, this::denied);
        test("member-draft-count", reader, "GET", base + "?status=DRAFT", null, 200,
                body -> list(body, List.of(), 0));
        test("outsider-list", outsider, "GET", base, null, 404, this::denied);
        test("outsider-detail", outsider, "GET", path, null, 404, this::denied);
        for (Account caller : List.of(reader, outsider)) {
            String label = caller == reader ? "member" : "outsider";
            test(label + "-create-denied", caller, "POST", base, Map.of("name", "Denied"), 403, this::denied);
            test(label + "-patch-denied", caller, "PATCH", path,
                    Map.of("expectedVersion", 0, "name", "Denied"), 403, this::denied);
            test(label + "-publish-denied", caller, "POST", path + "/publish",
                    Map.of("expectedVersion", 0), 403, this::denied);
            test(label + "-cancel-denied", caller, "POST", path + "/cancel",
                    Map.of("expectedVersion", 0), 403, this::denied);
            test(label + "-delete-denied", caller, "DELETE", path + "?expectedVersion=0", null, 403, this::denied);
            require(events.findById(first).orElseThrow().getVersion() == 0, "Denied writes changed version");
        }
        test("publish-undated", owner, "POST", path + "/publish", Map.of("expectedVersion", 0), 400,
                body -> error(body, "INVALID_EVENT_REQUEST"));
        test("patch-time", owner, "PATCH", path, Map.of("expectedVersion", 0,
                "startTime", START, "description", MARKER + "-notes"), 200,
                body -> detail(body, "DRAFT", 1));
        test("stale-patch", owner, "PATCH", path, Map.of("expectedVersion", 0, "name", "Stale"), 409,
                body -> error(body, "EVENT_VERSION_CONFLICT"));
        test("atomic-invalid", owner, "PATCH", path, Map.of("expectedVersion", 1,
                "name", "Partial", "status", "PUBLISHED"), 400, body -> error(body, "INVALID_EVENT_REQUEST"));
        require(events.findById(first).orElseThrow().getName().equals(MARKER), "Atomic patch leaked mutation");
        test("publish", owner, "POST", path + "/publish", Map.of("expectedVersion", 1), 200,
                body -> detail(body, "PUBLISHED", 2));
        test("member-published-detail", reader, "GET", path, null, 200, body -> {
            detail(body, "PUBLISHED", 2);
            require(START.equals(body.at("/data/startTime").asText()), "Civil time changed");
        });
        test("member-page-count", reader, "GET", base + "?size=1&page=0", null, 200,
                body -> list(body, List.of(first), 1));
        test("range-from-inclusive", reader, "GET", base + "?from=" + START
                + "&to=2026-11-15T10:00:00", null, 200, body -> list(body, List.of(first), 1));
        test("range-to-exclusive", reader, "GET", base + "?from=2026-11-15T08:00:00&to=" + START,
                null, 200, body -> list(body, List.of(), 0));
        test("repeat-publish", owner, "POST", path + "/publish", Map.of("expectedVersion", 2), 409,
                body -> error(body, "EVENT_STATE_CONFLICT"));
        test("cancel", owner, "POST", path + "/cancel", Map.of("expectedVersion", 2), 200,
                body -> detail(body, "CANCELLED", 3));
        test("member-cancelled-detail", reader, "GET", path, null, 200,
                body -> detail(body, "CANCELLED", 3));
        test("delete-cancelled", owner, "DELETE", path + "?expectedVersion=3", null, 409,
                body -> error(body, "EVENT_STATE_CONFLICT"));

        JsonNode linked = test("create-references", owner, "POST", base, Map.of("name", MARKER,
                "description", MARKER + "-notes", "startTime", START, "relatedMemberId", source,
                "locationId", location), 201, body -> detail(body, "DRAFT", 0)).path("data");
        long second = linked.path("id").longValue();
        String linkedPath = base + "/" + second;
        test("location-in-use", owner, "DELETE", locationBase + "/" + location, null, 409,
                body -> error(body, "LOCATION_IN_USE"));
        test("cross-clan-reference", owner, "PATCH", linkedPath,
                Map.of("expectedVersion", 0, "locationId", otherLocation), 400,
                body -> error(body, "INVALID_EVENT_REFERENCE"));
        require(events.findById(second).orElseThrow().getLocation().getId() == location,
                "Rejected reference changed database");
        response(owner, "PATCH", locationBase + "/" + location, Map.of("visibility", "PRIVATE"), 200);
        test("private-reference-publish", owner, "POST", linkedPath + "/publish",
                Map.of("expectedVersion", 0), 409, body -> error(body, "EVENT_REFERENCE_NOT_SHAREABLE"));
        response(owner, "PATCH", locationBase + "/" + location, Map.of("visibility", "MEMBERS_ONLY"), 200);
        test("reference-publish", owner, "POST", linkedPath + "/publish", Map.of("expectedVersion", 0), 200,
                body -> detail(body, "PUBLISHED", 1));
        response(owner, "PATCH", locationBase + "/" + location, Map.of("visibility", "PRIVATE"), 200);
        test("location-privacy-detail", reader, "GET", linkedPath, null, 404, this::denied);
        test("location-privacy-count", reader, "GET", base, null, 200,
                body -> list(body, List.of(first), 1));
        test("owner-private-reference", owner, "GET", linkedPath, null, 200,
                body -> detail(body, "PUBLISHED", 1));
        response(owner, "PATCH", locationBase + "/" + location, Map.of("visibility", "MEMBERS_ONLY"), 200);
        String treeBase = "/api/v1/family-trees/" + tree;
        JsonNode preview = response(owner, "GET", treeBase + "/merge-preview?sourceMemberId=" + source
                + "&targetMemberId=" + target, null, 200).path("data");
        response(owner, "POST", treeBase + "/merge", Map.of("sourceMemberId", source, "targetMemberId", target,
                "expectedTreeVersion", preview.path("treeVersion").longValue(),
                "expectedSourceVersion", preview.at("/source/version").longValue(),
                "expectedTargetVersion", preview.at("/target/version").longValue()), 200);
        test("merge-canonical-reference", reader, "GET", linkedPath, null, 200, body -> {
            detail(body, "PUBLISHED", 2);
            require(body.at("/data/relatedMemberId").longValue() == target, "Merge reference not canonical");
        });
        test("merge-stale-patch", owner, "PATCH", linkedPath,
                Map.of("expectedVersion", 1, "relatedMemberId", source), 409,
                body -> error(body, "EVENT_VERSION_CONFLICT"));
        test("merged-source-reattach", owner, "PATCH", linkedPath,
                Map.of("expectedVersion", 2, "relatedMemberId", source), 400,
                body -> error(body, "INVALID_EVENT_REFERENCE"));
        JsonNode privacy = setup(owner, treeBase + "/privacy-requests", Map.of("memberId", target,
                "reason", "Synthetic HTTP test removal"));
        String process = treeBase + "/privacy-requests/" + privacy.path("id").longValue() + "/process";
        JsonNode held = response(owner, "POST", process, privacyBody(privacy, false), 200).path("data");
        require("REQUIRES_MANUAL_REVIEW".equals(held.path("status").asText()), "Privacy hold absent");
        test("privacy-owner-hidden", owner, "GET", linkedPath, null, 404, this::denied);
        test("privacy-member-hidden", reader, "GET", linkedPath, null, 404, this::denied);
        test("privacy-count", owner, "GET", base, null, 200, body -> list(body, List.of(first), 1));
        Map<String, Object> detach = new HashMap<>();
        detach.put("expectedVersion", 2);
        detach.put("relatedMemberId", null);
        detach.put("name", MARKER);
        test("privacy-detach-denied", owner, "PATCH", linkedPath, detach, 409,
                body -> error(body, "EVENT_PRIVACY_HOLD"));
        JsonNode completed = response(owner, "POST", process, privacyBody(held, true), 200).path("data");
        require("COMPLETED".equals(completed.path("status").asText()), "Privacy completion absent");
        Event sanitized = events.findById(second).orElseThrow();
        require(!sanitized.getName().contains(MARKER) && sanitized.getDescription() == null
                && sanitized.getVersion() > 2 && events.countMedia(second) == 0, "Privacy sanitization failed");
        test("privacy-stale-restore-denied", owner, "PATCH", linkedPath, detach, 409,
                body -> error(body, "EVENT_PRIVACY_HOLD"));
        JsonNode deletable = test("create-deletable", owner, "POST", base, Map.of("name", "Synthetic deletion"),
                201, body -> detail(body, "DRAFT", 0)).path("data");
        long deleted = deletable.path("id").longValue();
        test("delete-empty-draft", owner, "DELETE", base + "/" + deleted + "?expectedVersion=0", null, 204,
                body -> require(body == null && !events.existsById(deleted), "Draft deletion failed"));
        event02(context, owner, reader, clan, tree);
        eventMedia(context, owner, reader, outsider, base);
        verify(mail, times(3)).sendEmailVerificationOtp(anyString(), anyString());
        verifyNoMoreInteractions(mail);
        verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class),
                context.getBean(EvidenceFileStorage.class));
        System.out.println("HTTP E2E SUMMARY: PASS=" + passed + " FAIL=0 BLOCKED=0 requests=" + requests);
        System.out.println("External provider calls: 0; verification mail captured by mock only");
    }

    private void eventMedia(ConfigurableApplicationContext context, Account owner, Account reader,
            Account outsider, String base) throws Exception {
        StorageService storage = context.getBean(StorageService.class);
        doAnswer(call -> {
            require(!TransactionSynchronizationManager.isActualTransactionActive(), "Storage inside transaction");
            return new PrivateMediaFileResponse("https://private.invalid/mock-only", "PUT", Instant.now().plusSeconds(300),
                    Map.of("Content-Type", "image/png"));
        }).when(storage).privateMediaUpload(anyString(), anyString(), anyLong());
        doAnswer(call -> {
            require(!TransactionSynchronizationManager.isActualTransactionActive(), "Storage inside transaction");
            return call.getArgument(1);
        }).when(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        doAnswer(call -> {
            require(!TransactionSynchronizationManager.isActualTransactionActive(), "Storage inside transaction");
            return new PrivateMediaFileResponse("https://private.invalid/mock-only", "GET", Instant.now().plusSeconds(60), Map.of());
        }).when(storage).privateMediaDownload(anyString());
        long event = test("media-create-event", owner, "POST", base, Map.of("name", "Synthetic images", "startTime", START),
                201, body -> detail(body, "DRAFT", 0)).at("/data/id").longValue();
        String path = base + "/" + event;
        String media = path + "/media";
        var upload = Map.of("contentType", "image/png", "fileSize", 12, "expectedVersion", 0);
        test("media-guest-denied", null, "GET", media, null, 401, this::denied);
        test("media-member-write-denied", reader, "POST", media + "/uploads", upload, 403, this::denied);
        test("media-client-key-denied", owner, "POST", media + "/uploads",
                Map.of("contentType", "image/png", "fileSize", 12, "expectedVersion", 0, "objectKey", "arbitrary"),
                400, this::denied);
        long ticket = test("media-private-ticket", owner, "POST", media + "/uploads", upload, 201, body -> {
            require("PUT".equals(body.at("/data/file/httpMethod").asText()), "Private upload missing");
            require(!body.toString().contains("publicUrl") && !body.toString().contains("sourceKey"), "Public upload leak");
        }).at("/data/uploadId").longValue();
        String finalizePath = media + "/uploads/" + ticket + "/finalize";
        long asset = test("media-finalize", owner, "POST", finalizePath, Map.of("expectedVersion", 0), 200, body -> {
            require(body.at("/data/eventVersion").longValue() == 1, "Media version mismatch");
            require(!body.toString().contains("fileUrl") && !body.toString().contains("sealedKey"), "Media metadata leak");
        }).at("/data/media/id").longValue();
        test("media-finalize-retry", owner, "POST", finalizePath, Map.of("expectedVersion", 0), 200,
                body -> require(body.at("/data/media/id").longValue() == asset, "Finalize duplicated asset"));
        test("media-draft-member-hidden", reader, "GET", media, null, 404, this::denied);
        test("media-publish", owner, "POST", path + "/publish", Map.of("expectedVersion", 1), 200,
                body -> detail(body, "PUBLISHED", 2));
        test("media-member-list", reader, "GET", media + "?size=1", null, 200, body -> {
            mediaList(body, List.of(asset), 1);
            require(!body.toString().contains("url") && !body.toString().contains("email"), "List URL or PII leak");
        });
        test("media-outsider-hidden", outsider, "GET", media, null, 404, this::denied);
        test("media-member-download", reader, "GET", media + "/" + asset + "/download", null, 200,
                body -> require("GET".equals(body.at("/data/httpMethod").asText()), "Private download absent"));
        test("media-detach-stale", owner, "DELETE", media + "/" + asset + "?expectedVersion=1", null, 409, this::denied);
        test("media-detach", owner, "DELETE", media + "/" + asset + "?expectedVersion=2", null, 204,
                body -> require(body == null, "Detach body must be empty"));
        test("media-detached-count", reader, "GET", media, null, 200, body -> mediaList(body, List.of(), 0));
        test("media-detached-download-denied", reader, "GET", media + "/" + asset + "/download", null, 404, this::denied);
        test("media-retry-cannot-restore", owner, "POST", finalizePath, Map.of("expectedVersion", 0), 404, this::denied);
        test("media-reattach", owner, "POST", media + "/" + asset, Map.of("expectedVersion", 3), 200,
                body -> require(body.at("/data/eventVersion").longValue() == 4, "Reattach version mismatch"));
        test("media-paging-rejects-unknown", reader, "GET", media + "?sort=id", null, 400, this::denied);
        verify(storage).privateMediaUpload(anyString(), anyString(), anyLong());
        verify(storage).sealPrivateMedia(anyString(), anyString(), anyString(), anyLong());
        verify(storage).privateMediaDownload(anyString());
        verifyNoMoreInteractions(storage);
    }

    private void mediaList(JsonNode body, List<Long> expected, long total) {
        JsonNode data = body.path("data");
        require(data.path("totalElements").longValue() == total, "Media ACL count mismatch");
        Set<String> allowed = Set.of("id", "mediaType", "mimeType", "fileSize", "createdAt");
        List<Long> ids = new ArrayList<>();
        data.path("content").forEach(row -> {
            ids.add(row.path("id").longValue());
            row.fieldNames().forEachRemaining(field -> require(allowed.contains(field), "Unexpected media field"));
        });
        require(ids.equals(expected) && new HashSet<>(ids).size() == ids.size(), "Media page content mismatch");
    }

    private void event02(ConfigurableApplicationContext context, Account owner, Account reader, long clan, long tree)
            throws Exception {
        long member = setup(owner, "/api/v1/family-members", Map.of("familyTreeId", tree,
                "fullName", "Synthetic anniversary source", "deathAnniversary", Map.of("calendar", "SOLAR",
                        "precision", "DAY", "qualifier", "EXACT", "month", 11, "day", 15)))
                .path("id").longValue();
        String anniversary = "/api/v1/clans/" + clan + "/members/" + member + "/anniversaries";
        JsonNode preview = test("anniversary-preview", owner, "GET", anniversary + "?year=2026", null, 200,
                body -> require("READY".equals(body.at("/data/status").asText())
                        && "2026-11-15".equals(body.at("/data/occurrences/0/solarDate").asText()), "Preview mismatch"))
                .path("data");
        test("anniversary-owner-only", reader, "GET", anniversary + "?year=2026", null, 403, this::denied);
        test("anniversary-no-jwt", null, "GET", anniversary + "?year=2026", null, 401, this::denied);
        Map<String, Object> input = Map.of("year", 2026, "time", "09:00:00", "name", "Synthetic anniversary",
                "expectedTreeVersion", preview.path("treeVersion").longValue(),
                "expectedMemberVersion", preview.path("memberVersion").longValue());
        long event = test("anniversary-generate-draft", owner, "POST", anniversary, input, 200,
                body -> require("DRAFT".equals(body.at("/data/0/status").asText()), "Generated Event not draft"))
                .at("/data/0/id").longValue();
        test("anniversary-idempotent", owner, "POST", anniversary, input, 200,
                body -> require(body.at("/data/0/id").longValue() == event, "Duplicate occurrence"));
        String eventPath = "/api/v1/clans/" + clan + "/events/" + event;
        test("anniversary-draft-hidden", reader, "GET", eventPath, null, 404, this::denied);
        test("anniversary-publish", owner, "POST", eventPath + "/publish", Map.of("expectedVersion", 0), 200,
                body -> detail(body, "PUBLISHED", 1));
        String rules = eventPath + "/notification-rules";
        Map<String, Object> ruleBody = Map.of("name", "Synthetic reminder", "channel", "IN_APP",
                "triggerBeforeMinutes", 60, "enabled", true, "expectedEventVersion", 1);
        long rule = test("reminder-rule-create", owner, "POST", rules, ruleBody, 201,
                body -> require("IN_APP".equals(body.at("/data/channel").asText()), "Unsupported channel persisted"))
                .at("/data/id").longValue();
        test("reminder-rule-member-denied", reader, "POST", rules, ruleBody, 403, this::denied);
        var unsupported = new HashMap<>(ruleBody);
        unsupported.put("channel", "SMS");
        test("reminder-sms-rejected", owner, "POST", rules, unsupported, 400,
                body -> error(body, "UNSUPPORTED_NOTIFICATION_CHANNEL"));
        String inbox = "/api/v1/notifications";
        test("reminder-preference-optout", owner, "PUT", inbox + "/preferences/MEMORIAL",
                Map.of("channel", "IN_APP", "enabled", false), 200,
                body -> require(!body.at("/data/enabled").booleanValue(), "Opt-out ignored"));
        test("inbox-no-jwt", null, "GET", inbox, null, 401, this::denied);
        test("inbox-self-only-query", reader, "GET", inbox + "?userId=" + owner.id(), null, 400, this::denied);
        // Controlled worker time avoids waiting for a real future anniversary. HTTP APIs are all real curl.
        ReminderWorker worker = context.getBean(ReminderWorker.class);
        var due = LocalDateTime.parse(START).atZone(ZoneId.of("Asia/Ho_Chi_Minh")).toInstant().minusSeconds(3600);
        long cursor = 0;
        do {
            cursor = worker.planBatch(cursor, due);
        } while (cursor != 0);
        var jobs = context.getBean(EventReminderJobRepository.class).findByRuleIdOrderById(rule);
        require(jobs.size() == 1 && jobs.get(0).getRecipient().getId() == reader.id(), "Preference recipient mismatch");
        var claims = worker.claim(due, 100).stream().filter(claim -> claim.jobId().equals(jobs.get(0).getId())).toList();
        require(claims.size() == 1 && worker.deliver(claims.get(0), due), "IN_APP delivery failed");
        require(!worker.deliver(claims.get(0), due), "Duplicate IN_APP delivery");
        long notification = test("inbox-recipient-and-no-pii", reader, "GET", inbox + "?size=1", null, 200, body -> {
            require(body.at("/data/totalElements").longValue() == 1
                    && body.at("/data/content/0/eventId").longValue() == event, "Inbox ACL mismatch");
            require(!body.toString().contains(MARKER) && !body.toString().contains("email")
                    && !body.toString().contains("phone") && !body.toString().contains("claimToken"), "Private notification payload");
        }).at("/data/content/0/id").longValue();
        test("inbox-owner-optedout", owner, "GET", inbox, null, 200,
                body -> require(body.at("/data/totalElements").longValue() == 0, "Wrong recipient"));
        test("inbox-cross-user-read-denied", owner, "POST", inbox + "/" + notification + "/read", null, 404, this::denied);
        test("inbox-read-self", reader, "POST", inbox + "/" + notification + "/read", null, 204,
                body -> require(body == null, "Read command must be empty"));
        test("inbox-read-state", reader, "GET", inbox, null, 200,
                body -> require("READ".equals(body.at("/data/content/0/status").asText()), "Unread state persisted"));
        test("reminder-event-cancel", owner, "POST", eventPath + "/cancel", Map.of("expectedVersion", 1), 200,
                body -> detail(body, "CANCELLED", 2));
        test("inbox-cancelled-event-hidden", reader, "GET", inbox, null, 200,
                body -> require(body.at("/data/totalElements").longValue() == 0, "Cancelled reminder leaked"));
    }

    private Account account(String label, Map<String, String> mailbox) throws Exception {
        String email = "event-http-" + UUID.randomUUID() + "@example.test";
        String password = "Test-" + UUID.randomUUID() + "-Aa1!";
        JsonNode registered = response(null, "POST", "/api/v1/auth/register",
                Map.of("email", email, "password", password, "fullName", "Synthetic " + label), 201);
        long id = registered.at("/data/id").longValue();
        String otp = mailbox.remove(email);
        require(otp != null, "Mock mailbox did not capture activation code");
        response(null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), 200);
        JsonNode login = response(null, "POST", "/api/v1/auth/login",
                Map.of("email", email, "password", password), 200);
        require(login.at("/data/user/id").longValue() == id, "Login account mismatch");
        String token = login.at("/data/accessToken").asText();
        require(!token.isEmpty(), "Missing login access token");
        Account account = new Account(id, token);
        require(response(account, "GET", "/api/v1/users/me", null, 200).at("/data/id").longValue() == id,
                "Authenticated principal mismatch");
        System.out.println("LOGIN " + label + ": HTTP 200; distinct principal verified");
        return account;
    }

    private JsonNode setup(Account caller, String path, Object body) throws Exception {
        return response(caller, "POST", path, body, 201).path("data");
    }

    private Map<String, Object> privacyBody(JsonNode request, boolean attest) {
        return Map.of("expectedVersion", request.path("version").longValue(), "expectedMemberVersion",
                request.path("memberVersion").longValue(), "externalCopiesHandled", attest,
                "confirmation", "REMOVE_DIRECT_IDENTIFIERS");
    }

    private JsonNode test(String label, Account caller, String method, String path, Object body,
            int status, Consumer<JsonNode> assertion) throws Exception {
        try {
            JsonNode result = response(caller, method, path, body, status);
            if (status != 204) {
                require(result.path("status").intValue() == status, "Event envelope status mismatch");
            }
            assertion.accept(result);
            passed++;
            System.out.println("EV-HTTP-" + String.format("%02d", passed) + " | " + label
                    + " | expected=" + status + " actual=" + status + " | data=PASS | PASS");
            return result;
        } catch (Exception | AssertionError failure) {
            System.err.println("EV-HTTP case " + label + " | FAIL; sensitive diagnostics suppressed");
            throw failure;
        }
    }

    private JsonNode response(Account caller, String method, String path, Object body, int status) throws Exception {
        Path directory = Files.createTempDirectory("vietlineage-event-http-");
        Path response = directory.resolve("response.json");
        Path headers = directory.resolve("headers.txt");
        Path request = directory.resolve("request.json");
        Process curl = null;
        try {
            List<String> command = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*",
                    "--connect-timeout", "5", "--max-time", "20", "-X", method, "-o", response.toString(),
                    "-D", headers.toString(), "-w", "%{http_code}", "--config", "-"));
            if (body != null) {
                Files.writeString(request, json.writeValueAsString(body), StandardCharsets.UTF_8);
                command.addAll(List.of("-H", "Content-Type: application/json", "--data-binary", "@" + request));
            }
            command.add(origin + path);
            curl = new ProcessBuilder(command).start();
            // Authorization travels through stdin, not the process command line or a token file.
            try (var input = curl.getOutputStream()) {
                if (caller != null) {
                    input.write(("header = \"Authorization: Bearer " + caller.token() + "\"\n")
                            .getBytes(StandardCharsets.UTF_8));
                }
            }
            require(curl.waitFor(25, TimeUnit.SECONDS), "curl timeout");
            require(curl.exitValue() == 0, "curl transport failure");
            int actual = Integer.parseInt(new String(curl.getInputStream().readAllBytes(), StandardCharsets.UTF_8));
            requests++;
            String raw = Files.readString(response, StandardCharsets.UTF_8);
            JsonNode result = raw.isEmpty() ? null : json.readTree(raw);
            if (actual != status) {
                System.err.println("HTTP mismatch: expected=" + status + " actual=" + actual
                        + " errorCode=" + safeCode(result));
            }
            require(actual == status, "Unexpected HTTP status");
            if (status == 204) {
                require(result == null, "204 must be empty");
            } else {
                require(result != null && result.isObject(), "Expected JSON response object");
            }
            if (path.contains("/events") || path.contains("/anniversaries") || path.startsWith("/api/v1/notifications")) {
                require(Files.readString(headers).toLowerCase(Locale.ROOT).contains("no-store"),
                        "Missing Event no-store header");
            }
            return result;
        } finally {
            if (curl != null && curl.isAlive()) {
                curl.destroyForcibly();
                curl.waitFor(5, TimeUnit.SECONDS);
            }
            // Parse/status/assertions always run before deleting this request's private artifacts.
            Files.deleteIfExists(request);
            Files.deleteIfExists(response);
            Files.deleteIfExists(headers);
            Files.deleteIfExists(directory);
        }
    }

    private String safeCode(JsonNode response) {
        String code = response == null ? "NONE" : response.path("errorCode").asText("NONE");
        return code.matches("[A-Z_]{1,80}") ? code : "REDACTED";
    }

    private void detail(JsonNode body, String status, long version) {
        JsonNode data = body.path("data");
        require(data.isObject() && status.equals(data.path("status").asText())
                && data.path("version").longValue() == version, "Event status/version assertion failed");
        require("Asia/Ho_Chi_Minh".equals(data.path("timeZone").asText()), "Event timezone mismatch");
        data.fieldNames().forEachRemaining(field -> require(DETAIL_FIELDS.contains(field), "Unexpected Event field"));
        require(!body.toString().contains("passwordHash") && !body.toString().contains("accessToken"),
                "Nested private data returned");
    }

    private void list(JsonNode body, List<Long> expected, long total) {
        JsonNode data = body.path("data");
        require(data.path("totalElements").longValue() == total, "ACL count mismatch");
        List<Long> ids = new ArrayList<>();
        data.path("content").forEach(row -> {
            ids.add(row.path("id").longValue());
            row.fieldNames().forEachRemaining(field -> require(DETAIL_FIELDS.contains(field)
                    && !field.equals("description"), "Unexpected summary field"));
        });
        require(ids.equals(expected) && new HashSet<>(ids).size() == ids.size(), "ACL page content mismatch");
    }

    private void denied(JsonNode body) {
        require(!body.has("data") && !body.toString().contains(MARKER)
                && !body.toString().contains("email") && !body.toString().contains("phone")
                && !body.toString().contains("passwordHash"), "Denied response disclosed private data");
    }

    private void error(JsonNode body, String code) {
        denied(body);
        require(code.equals(body.path("errorCode").asText()), "Error code mismatch");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError(message);
        }
    }

    private record Account(long id, String token) {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Providers {
        @Bean
        @Primary
        MailService eventHttpMail() {
            return mock(MailService.class);
        }

        @Bean
        @Primary
        TwilioVerifyClient eventHttpTwilio() {
            return mock(TwilioVerifyClient.class);
        }

        @Bean
        @Primary
        GoongMapsService eventHttpGoong() {
            return mock(GoongMapsService.class);
        }

        @Bean
        @Primary
        StorageService eventHttpStorage() {
            return mock(StorageService.class);
        }

        @Bean
        @Primary
        EvidenceFileStorage eventHttpEvidence() {
            return mock(EvidenceFileStorage.class);
        }
    }
}
