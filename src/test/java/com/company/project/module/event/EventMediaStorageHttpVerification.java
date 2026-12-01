package com.company.project.module.event;

import com.company.project.VietLineageApplication;
import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.config.StorageConfig;
import com.company.project.module.storage.dto.request.PresignedUploadRequest;
import com.company.project.module.storage.dto.response.PresignedUploadResponse;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.storage.service.StorageService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import software.amazon.awssdk.core.sync.RequestBody;
import software.amazon.awssdk.services.s3.S3Client;
import software.amazon.awssdk.services.s3.model.CopyObjectRequest;
import software.amazon.awssdk.services.s3.model.GetBucketPolicyRequest;
import software.amazon.awssdk.services.s3.model.GetBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.HeadObjectRequest;
import software.amazon.awssdk.services.s3.model.PutBucketVersioningRequest;
import software.amazon.awssdk.services.s3.model.PutBucketPolicyRequest;
import software.amazon.awssdk.services.s3.model.PutObjectRequest;
import software.amazon.awssdk.services.s3.model.S3Exception;
import software.amazon.awssdk.services.s3.model.VersioningConfiguration;
import software.amazon.awssdk.services.s3.model.BucketVersioningStatus;

import javax.sql.DataSource;
import javax.xml.XMLConstants;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.ByteArrayInputStream;
import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

/** Explicit opt-in only: new PostgreSQL database and owned loopback MinIO, never a cloud bucket. */
public final class EventMediaStorageHttpVerification {
    private static final String S3_ORIGIN = "http://127.0.0.1:19036";
    private static final String FE_ORIGIN = "http://127.0.0.1:5173";
    private static final String PUBLIC_BUCKET = "vl-media02-public";
    private static final String PRIVATE_BUCKET = "vl-media02-private";
    private static final long MAX_SIZE = 20L * 1024 * 1024;
    private static final byte[] PNG = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jV4kAAAAASUVORK5CYII=");
    private final ObjectMapper json;
    private final DataSource database;
    private final S3Client s3;
    private final String origin;
    private int passed;
    private int requests;

    private EventMediaStorageHttpVerification(ConfigurableApplicationContext context) {
        json = context.getBean(ObjectMapper.class);
        database = context.getBean(DataSource.class);
        s3 = context.getBean(S3Client.class);
        origin = "http://127.0.0.1:" + ((ServletWebServerApplicationContext) context).getWebServer().getPort();
    }

    public static void main(String[] args) {
        try {
            require("true".equals(System.getenv("EVENT_MEDIA_STORAGE_E2E")), "Explicit opt-in required");
            String jdbc = System.getenv("DB_URL");
            require(jdbc != null && jdbc.matches("jdbc:postgresql://127\\.0\\.0\\.1:15437/"
                    + "genealogy_media02_[a-f0-9]{32}_http$"), "Owned new database required");
            require(S3_ORIGIN.equals(System.getenv("STORAGE_S3_ENDPOINT")), "Loopback MinIO required");
            require(PUBLIC_BUCKET.equals(System.getenv("STORAGE_S3_BUCKET"))
                    && PRIVATE_BUCKET.equals(System.getenv("STORAGE_PRIVATE_BUCKET")), "Test buckets required");
            require("true".equals(System.getenv("STORAGE_S3_PATH_STYLE")), "Path style required");
            // Private confirmation is enabled only after provisioning/anonymous-denial checks below.
            provision();
            try (ConfigurableApplicationContext context = new SpringApplicationBuilder(
                    VietLineageApplication.class, Providers.class).run(
                    "--spring.profiles.active=postgres", "--spring.datasource.url=" + jdbc,
                    "--spring.jpa.hibernate.ddl-auto=validate", "--spring.flyway.enabled=true",
                    "--app.event-reminders.enabled=false", "--app.storage.s3.private-bucket-confirmed=true",
                    "--app.storage.s3.endpoint=" + S3_ORIGIN, "--app.storage.s3.presigner-endpoint=" + S3_ORIGIN,
                    "--app.storage.s3.region=us-east-1", "--app.storage.s3.path-style-access-enabled=true",
                    "--app.storage.s3.bucket=" + PUBLIC_BUCKET, "--app.storage.s3.private-bucket=" + PRIVATE_BUCKET,
                    "--server.address=127.0.0.1", "--server.port=0",
                    "--logging.level.root=WARN", "--logging.level.com.company.project=WARN",
                    "--logging.level.org.springframework.boot.autoconfigure.security=ERROR")) {
                new EventMediaStorageHttpVerification(context).run(context, jdbc);
            }
        } catch (Throwable failure) {
            // Do not expose arbitrary provider exceptions, responses, URLs, credentials or tokens.
            System.err.println("MEDIA STORAGE E2E FAIL: " + failure.getClass().getSimpleName());
            System.exit(1);
        }
    }

    private static S3Client localClient() {
        return new StorageConfig().evidenceS3Client(S3_ORIGIN, "us-east-1",
                System.getenv("STORAGE_ACCESS_KEY_ID"), System.getenv("STORAGE_SECRET_ACCESS_KEY"), true);
    }

    private static void provision() throws Exception {
        try (S3Client client = localClient()) {
            require(client.listBuckets().buckets().isEmpty(), "MinIO data directory must be new");
            client.createBucket(b -> b.bucket(PUBLIC_BUCKET));
            client.createBucket(b -> b.bucket(PRIVATE_BUCKET));
            String publicPolicy = new ObjectMapper().writeValueAsString(Map.of("Version", "2012-10-17", "Statement",
                    List.of(Map.of("Effect", "Allow", "Principal", "*", "Action", List.of("s3:GetObject"),
                            "Resource", List.of("arn:aws:s3:::" + PUBLIC_BUCKET + "/*")))));
            client.putBucketPolicy(PutBucketPolicyRequest.builder().bucket(PUBLIC_BUCKET).policy(publicPolicy).build());
            client.putBucketVersioning(PutBucketVersioningRequest.builder().bucket(PRIVATE_BUCKET)
                    .versioningConfiguration(VersioningConfiguration.builder()
                            .status(BucketVersioningStatus.ENABLED).build()).build());
            client.putObject(PutObjectRequest.builder().bucket(PRIVATE_BUCKET).key("private-probe.png")
                    .contentType("image/png").build(), RequestBody.fromBytes(PNG));
            Raw result = curl(S3_ORIGIN + "/" + PRIVATE_BUCKET + "/private-probe.png", "GET", null, Map.of());
            require(result.status() == 403, "Private probe allowed anonymous read");
            require(xmlCode(result.bytes()).equals("AccessDenied"), "Anonymous error must be sanitized access denial");
            require(!Arrays.equals(result.bytes(), PNG), "Private probe content leaked");
            try {
                client.getBucketPolicy(GetBucketPolicyRequest.builder().bucket(PRIVATE_BUCKET).build());
                throw new AssertionError("New private bucket unexpectedly has a policy");
            } catch (S3Exception failure) {
                require(failure.statusCode() == 404 && "NoSuchBucketPolicy".equals(failure.awsErrorDetails().errorCode()),
                        "Bucket policy inspection failed");
            }
            require(client.getBucketVersioning(GetBucketVersioningRequest.builder().bucket(PRIVATE_BUCKET).build())
                    .status() == BucketVersioningStatus.ENABLED, "Versioning absent");
            System.out.println("PROVISION private bucket: no public policy, versioning enabled, anonymous GET=403");
        }
    }

    private void run(ConfigurableApplicationContext context, String jdbc) throws Exception {
        try (var connection = database.getConnection()) {
            require(connection.getMetaData().getURL().equals(jdbc)
                    && connection.getMetaData().getDatabaseMajorVersion() == 16, "Runtime database mismatch");
            System.out.println("MEDIA runtime: PostgreSQL " + connection.getMetaData().getDatabaseProductVersion());
        }
        Map<String, String> mailbox = new ConcurrentHashMap<>();
        doAnswer(call -> { mailbox.put(call.getArgument(0), call.getArgument(1)); return null; })
                .when(context.getBean(MailService.class)).sendEmailVerificationOtp(anyString(), anyString());
        Account owner = account("OWNER", mailbox);
        Account reader = account("MEMBER", mailbox);
        Account stranger = account("OUTSIDER", mailbox);
        require(owner.id() != reader.id() && reader.id() != stranger.id() && owner.id() != stranger.id(),
                "Distinct users required");
        JsonNode publicUpload = apiCase("generic-public-uploader-regression", owner, "POST",
                "/api/v1/storage/presigned-upload-url", Map.of("targetType", "USER_AVATAR", "fileName", "synthetic.png",
                        "contentType", "image/png", "fileSize", PNG.length), 200);
        String publicPut = publicUpload.path("uploadUrl").asText();
        String publicGet = publicUpload.path("publicUrl").asText();
        require(publicPut.startsWith(S3_ORIGIN + "/" + PUBLIC_BUCKET + "/")
                && publicGet.startsWith(S3_ORIGIN + "/" + PUBLIC_BUCKET + "/"), "Public uploader wrong test scope");
        storageCase("generic-public-real-put", publicPut, "PUT", PNG, Map.of("Content-Type", "image/png"), 200, null);
        Raw publicRead = curl(publicGet, "GET", null, Map.of());
        requests++;
        mark("public-control-anonymous-bytes HTTP " + publicRead.status(), publicRead.status() == 200
                && Arrays.equals(publicRead.bytes(), PNG));
        long clan = setup(owner, "/api/v1/clans", Map.of("name", "Synthetic storage clan",
                "code", "MEDIA-" + UUID.randomUUID())).path("id").longValue();
        setup(owner, "/api/v1/clans/" + clan + "/members", Map.of("userId", reader.id()));
        String events = "/api/v1/clans/" + clan + "/events";
        long event = setup(owner, events, Map.of("name", "Synthetic private-media event",
                "startTime", "2026-11-15T09:00:00")).path("id").longValue();
        String path = events + "/" + event;
        String media = path + "/media";
        apiCase("no-jwt", null, "GET", media, null, 401);
        apiCase("member-upload-denied", reader, "POST", media + "/uploads", metadata(0, PNG.length), 403);
        apiCase("outsider-list-denied", stranger, "GET", media, null, 404);
        apiCase("zero-size", owner, "POST", media + "/uploads", metadata(0, 0), 400);
        apiCase("above-20MiB", owner, "POST", media + "/uploads", metadata(0, MAX_SIZE + 1), 400);
        apiCase("svg-denied", owner, "POST", media + "/uploads",
                Map.of("expectedVersion", 0, "contentType", "image/svg+xml", "fileSize", 68), 400);
        require(count("select count(*) from event_media_uploads") == 0, "Denied tickets persisted");
        mark("denied-requests-create-no-ticket", true);

        JsonNode ticket = apiCase("issue-upload", owner, "POST", media + "/uploads", metadata(0, PNG.length), 201);
        long upload = ticket.path("uploadId").longValue();
        FileLink put = file(ticket.path("file"), "PUT", 300);
        require(put.headers().get("content-type").equals("image/png")
                && put.headers().get("content-length").equals(Integer.toString(PNG.length)), "Signed metadata missing");
        mark("signed-headers-canonical-and-size-bound", true);
        String source = objectKey(put.url(), "event-media-pending/" + event + "/");
        cors(put.url());
        Map<String, String> tampered = new HashMap<>(put.headers());
        tampered.put("content-type", "image/jpeg");
        storageCase("tampered-mime-signature", put.url(), "PUT", PNG, tampered, 403, null);
        Map<String, String> wrongSize = new HashMap<>(put.headers());
        wrongSize.put("content-length", Integer.toString(PNG.length - 1));
        storageCase("tampered-length-signature", put.url(), "PUT", Arrays.copyOf(PNG, PNG.length - 1), wrongSize, 403, null);
        storageCase("real-signed-put", put.url(), "PUT", PNG, put.headers(), 200, null);
        apiCase("member-finalize-denied", reader, "POST", media + "/uploads/" + upload + "/finalize",
                Map.of("expectedVersion", 0), 403);
        JsonNode finalized = apiCase("finalize-real-head-copy", owner, "POST",
                media + "/uploads/" + upload + "/finalize", Map.of("expectedVersion", 0), 200);
        long asset = finalized.at("/media/id").longValue();
        require(finalized.path("eventVersion").longValue() == 1 && finalized.at("/media/fileSize").longValue() == PNG.length,
                "Finalization metadata/version mismatch");
        mark("finalize-database-verified-once", count("select count(*) from event_media_uploads where status='VERIFIED'") == 1
                && count("select count(*) from event_media") == 1);
        apiCase("member-draft-download-hidden", reader, "GET", media + "/" + asset + "/download", null, 404);
        FileLink download = file(apiCase("owner-private-download", owner, "GET",
                media + "/" + asset + "/download", null, 200), "GET", 60);
        String sealed = objectKey(download.url(), "event-media/" + event + "/");
        require(!source.equals(sealed), "Unsealed object used for asset");
        storageCase("get-byte-hash-mime-disposition", download.url(), "GET", null, Map.of(), 200, PNG);
        storageCase("anonymous-pending-denied", S3_ORIGIN + "/" + PRIVATE_BUCKET + "/" + source,
                "GET", null, Map.of(), 403, null);
        storageCase("anonymous-sealed-denied", S3_ORIGIN + "/" + PRIVATE_BUCKET + "/" + sealed,
                "GET", null, Map.of(), 403, null);
        storageCase("get-signature-cannot-put-sealed", download.url(), "PUT", PNG, Map.of("content-type", "image/png"),
                403, null);
        byte[] replaced = PNG.clone();
        replaced[replaced.length - 1] ^= 1;
        storageCase("still-live-pending-put-replacement", put.url(), "PUT", replaced, put.headers(), 200, null);
        storageCase("sealed-unchanged-after-pending-overwrite", download.url(), "GET", null, Map.of(), 200, PNG);
        var oldHead = s3.headObject(HeadObjectRequest.builder().bucket(PRIVATE_BUCKET).key(source).build());
        s3.putObject(PutObjectRequest.builder().bucket(PRIVATE_BUCKET).key(source).contentType("image/png").build(),
                RequestBody.fromBytes(PNG));
        try {
            s3.copyObject(CopyObjectRequest.builder().bucket(PRIVATE_BUCKET)
                    .key("conditional-probe.png").copySource(PRIVATE_BUCKET + "/" + source)
                    .copySourceIfMatch(oldHead.eTag()).build());
            throw new AssertionError("Stale ETag conditional copy accepted");
        } catch (S3Exception failure) {
            mark("conditional-copy-stale-etag-rejected", failure.statusCode() == 412
                    && "PreconditionFailed".equals(failure.awsErrorDetails().errorCode()));
        }
        JsonNode retry = apiCase("finalize-idempotent", owner, "POST", media + "/uploads/" + upload + "/finalize",
                Map.of("expectedVersion", 0), 200);
        mark("retry-preserves-asset-and-version", retry.path("eventVersion").longValue() == 1
                && retry.at("/media/id").longValue() == asset && count("select count(*) from media_assets") == 1);
        apiCase("publish", owner, "POST", path + "/publish", Map.of("expectedVersion", 1), 200);
        JsonNode list = apiCase("member-list-safe", reader, "GET", media, null, 200);
        mark("list-allowlist-no-url-key-pii", safeList(list, asset));
        FileLink memberGet = file(apiCase("member-download", reader, "GET", media + "/" + asset + "/download", null, 200),
                "GET", 60);
        storageCase("member-real-file", memberGet.url(), "GET", null, Map.of(), 200, PNG);
        apiCase("outsider-download-hidden", stranger, "GET", media + "/" + asset + "/download", null, 404);
        apiCase("unlink", owner, "DELETE", media + "/" + asset + "?expectedVersion=2", null, 204);
        apiCase("unlinked-download-hidden", owner, "GET", media + "/" + asset + "/download", null, 404);
        apiCase("retry-cannot-reattach", owner, "POST", media + "/uploads/" + upload + "/finalize",
                Map.of("expectedVersion", 3), 404);
        storageCase("already-issued-get-not-instantly-revoked", memberGet.url(), "GET", null, Map.of(), 200, PNG);
        mark("unlink-retains-asset-and-object", count("select count(*) from media_assets where id=" + asset) == 1
                && s3.headObject(HeadObjectRequest.builder().bucket(PRIVATE_BUCKET).key(sealed).build()).contentLength() == PNG.length);
        apiCase("reattach", owner, "POST", media + "/" + asset, Map.of("expectedVersion", 3), 200);
        long other = setup(owner, events, Map.of("name", "Synthetic other event")).path("id").longValue();
        apiCase("cross-event-attach-denied", owner, "POST", events + "/" + other + "/media/" + asset,
                Map.of("expectedVersion", 0), 404);

        mismatch(owner, events);
        maximum(owner, events);
        hold(owner, reader, clan, events);
        long wait = Duration.between(Instant.now(), memberGet.expiresAt().plusSeconds(2)).toMillis();
        require(wait <= 65000, "Unexpected expiry wait");
        if (wait > 0) {
            // Real wall-clock signature expiry, not a timing-based concurrency assertion.
            System.out.println("WAIT actual signed GET expiry, at most 65 seconds");
            long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(wait);
            while (System.nanoTime() < deadline) {
                LockSupport.parkNanos(Math.min(TimeUnit.MILLISECONDS.toNanos(100), deadline - System.nanoTime()));
                require(!Thread.currentThread().isInterrupted(), "Expiry wait interrupted");
            }
        }
        Raw expired = storageCase("signed-get-expired", memberGet.url(), "GET", null, Map.of(), 403, null);
        mark("expiry-error-is-access-denied", xmlCode(expired.bytes()).equals("AccessDenied"));
        ObservedStorage observer = context.getBean(ObservedStorage.class);
        mark("storage-outside-tx-and-committed-claims", observer.uploads.get() >= 4
                && observer.seals.get() >= 4 && observer.downloads.get() >= 3);
        verifyNoInteractions(context.getBean(TwilioVerifyClient.class), context.getBean(GoongMapsService.class),
                context.getBean(EvidenceFileStorage.class));
        System.out.println("MEDIA STORAGE E2E SUMMARY: PASS=" + passed + " FAIL=0 BLOCKED=0 requests=" + requests);
    }

    private void mismatch(Account owner, String events) throws Exception {
        long id = setup(owner, events, Map.of("name", "Synthetic size mismatch")).path("id").longValue();
        String media = events + "/" + id + "/media";
        JsonNode ticket = api(owner, "POST", media + "/uploads", metadata(0, PNG.length), 201);
        FileLink put = file(ticket.path("file"), "PUT", 300);
        String key = objectKey(put.url(), "event-media-pending/" + id + "/");
        // Authorized operator fixture only: bypass PUT signature to test final HEAD guard on wrong metadata.
        s3.putObject(PutObjectRequest.builder().bucket(PRIVATE_BUCKET).key(key).contentType("image/png").build(),
                RequestBody.fromBytes(new byte[] { 1 }));
        String finalize = media + "/uploads/" + ticket.path("uploadId").longValue() + "/finalize";
        apiCase("head-size-mismatch", owner, "POST", finalize, Map.of("expectedVersion", 0), 409);
        mark("mismatch-releases-claim-no-link", count("select count(*) from event_media_uploads where event_id="
                + id + " and status='PENDING' and claim_token is null") == 1
                && count("select count(*) from event_media where event_id=" + id) == 0);
        s3.putObject(PutObjectRequest.builder().bucket(PRIVATE_BUCKET).key(key).contentType("image/jpeg").build(),
                RequestBody.fromBytes(PNG));
        apiCase("head-mime-mismatch", owner, "POST", finalize, Map.of("expectedVersion", 0), 409);
        storageCase("repair-pending-with-original-put", put.url(), "PUT", PNG, put.headers(), 200, null);
        apiCase("retry-after-mismatch", owner, "POST", finalize, Map.of("expectedVersion", 0), 200);
    }

    private void maximum(Account owner, String events) throws Exception {
        long id = setup(owner, events, Map.of("name", "Synthetic maximum size")).path("id").longValue();
        String media = events + "/" + id + "/media";
        JsonNode ticket = apiCase("exact-20MiB-accepted", owner, "POST", media + "/uploads", metadata(0, MAX_SIZE), 201);
        FileLink put = file(ticket.path("file"), "PUT", 300);
        // Synthetic padded image; validates byte size/metadata, not an image scanner or decoder.
        byte[] bytes = Arrays.copyOf(PNG, (int) MAX_SIZE);
        storageCase("exact-20MiB-real-put", put.url(), "PUT", bytes, put.headers(), 200, null);
        JsonNode finalized = apiCase("exact-20MiB-finalize", owner, "POST",
                media + "/uploads/" + ticket.path("uploadId").longValue() + "/finalize", Map.of("expectedVersion", 0), 200);
        FileLink get = file(api(owner, "GET", media + "/" + finalized.at("/media/id").longValue() + "/download", null, 200),
                "GET", 60);
        storageCase("exact-20MiB-download-hash", get.url(), "GET", null, Map.of(), 200, bytes);
    }

    private void hold(Account owner, Account reader, long clan, String events) throws Exception {
        long tree = setup(owner, "/api/v1/family-trees", Map.of("clanId", clan, "name", "Synthetic media tree"))
                .path("id").longValue();
        long member = setup(owner, "/api/v1/family-members", Map.of("familyTreeId", tree, "fullName", "Synthetic source"))
                .path("id").longValue();
        long id = setup(owner, events, Map.of("name", "Synthetic held event", "relatedMemberId", member,
                "startTime", "2026-11-15T09:00:00")).path("id").longValue();
        String path = events + "/" + id;
        String media = path + "/media";
        JsonNode ticket = api(owner, "POST", media + "/uploads", metadata(0, PNG.length), 201);
        FileLink put = file(ticket.path("file"), "PUT", 300);
        storageCase("privacy-fixture-put", put.url(), "PUT", PNG, put.headers(), 200, null);
        long asset = api(owner, "POST", media + "/uploads/" + ticket.path("uploadId").longValue() + "/finalize",
                Map.of("expectedVersion", 0), 200).at("/media/id").longValue();
        api(owner, "POST", path + "/publish", Map.of("expectedVersion", 1), 200);
        api(owner, "GET", media + "/" + asset + "/download", null, 200);
        String privacy = "/api/v1/family-trees/" + tree + "/privacy-requests";
        JsonNode request = setup(owner, privacy, Map.of("memberId", member, "reason", "Synthetic removal"));
        JsonNode held = api(owner, "POST", privacy + "/" + request.path("id").longValue() + "/process",
                Map.of("expectedVersion", request.path("version").longValue(), "expectedMemberVersion",
                        request.path("memberVersion").longValue(), "externalCopiesHandled", false,
                        "confirmation", "REMOVE_DIRECT_IDENTIFIERS"), 200);
        mark("privacy-flow-enters-hold", "REQUIRES_MANUAL_REVIEW".equals(held.path("status").asText()));
        apiCase("hold-owner-download-hidden", owner, "GET", media + "/" + asset + "/download", null, 404);
        apiCase("hold-member-download-hidden", reader, "GET", media + "/" + asset + "/download", null, 404);
        apiCase("hold-list-hidden", reader, "GET", media, null, 404);
        apiCase("hold-unlink-denied", owner, "DELETE", media + "/" + asset + "?expectedVersion=2", null, 409);
    }

    private void cors(String url) throws Exception {
        Raw allowed = curl(url, "OPTIONS", null, Map.of("Origin", FE_ORIGIN, "Access-Control-Request-Method", "PUT",
                "Access-Control-Request-Headers", "content-type"));
        requests++;
        mark("cors-put-preflight-allowed HTTP " + allowed.status(), allowed.status() == 204
                && allowed.header("access-control-allow-origin").equals(FE_ORIGIN)
                && allowed.header("access-control-allow-methods").contains("PUT")
                && allowed.header("access-control-allow-headers").toLowerCase(Locale.ROOT).contains("content-type"));
        Raw denied = curl(url, "OPTIONS", null, Map.of("Origin", "https://untrusted.example.test",
                "Access-Control-Request-Method", "PUT", "Access-Control-Request-Headers", "content-type"));
        requests++;
        mark("cors-untrusted-origin-no-allow HTTP " + denied.status(), denied.header("access-control-allow-origin").isEmpty());
    }

    private FileLink file(JsonNode data, String method, int seconds) {
        require(method.equals(data.path("httpMethod").asText()), "Signed method mismatch");
        Instant expiry = Instant.parse(data.path("expiresAt").asText());
        require(Duration.between(Instant.now(), expiry).getSeconds() <= seconds
                && expiry.isAfter(Instant.now()), "Signed expiry invalid");
        String url = data.path("url").asText();
        require(url.startsWith(S3_ORIGIN + "/" + PRIVATE_BUCKET + "/"), "Signed URL escaped test endpoint");
        Map<String, String> query = new HashMap<>();
        for (String pair : URI.create(url).getRawQuery().split("&")) {
            String[] parts = pair.split("=", 2);
            query.put(parts[0], URLDecoder.decode(parts[1], StandardCharsets.UTF_8));
        }
        require(Integer.toString(seconds).equals(query.get("X-Amz-Expires")), "Signature duration changed");
        Map<String, String> headers = new HashMap<>();
        data.path("requiredHeaders").fields().forEachRemaining(entry -> {
            require(entry.getKey().equals(entry.getKey().toLowerCase(Locale.ROOT)) && !entry.getKey().equals("host"),
                    "Noncanonical signed header");
            headers.put(entry.getKey(), entry.getValue().asText());
        });
        return new FileLink(url, expiry, Map.copyOf(headers));
    }

    private Account account(String label, Map<String, String> mailbox) throws Exception {
        String email = "storage-" + UUID.randomUUID() + "@example.test";
        String password = "Test-" + UUID.randomUUID() + "-Aa1!";
        long id = api(null, "POST", "/api/v1/auth/register", Map.of("email", email, "password", password,
                "fullName", "Synthetic " + label), 201).path("id").longValue();
        String otp = mailbox.remove(email);
        require(otp != null, "Mock email verification missing");
        api(null, "POST", "/api/v1/auth/verify-email", Map.of("email", email, "otp", otp), 200);
        JsonNode login = api(null, "POST", "/api/v1/auth/login", Map.of("email", email, "password", password), 200);
        require(login.at("/user/id").longValue() == id, "Wrong login principal");
        Account account = new Account(id, login.path("accessToken").asText());
        require(!account.token().isBlank() && api(account, "GET", "/api/v1/users/me", null, 200).path("id").longValue() == id,
                "Invalid principal");
        System.out.println("LOGIN " + label + ": HTTP 200; principal verified");
        return account;
    }

    private Map<String, Object> metadata(long version, long size) {
        return Map.of("expectedVersion", version, "contentType", "image/png", "fileSize", size);
    }

    private JsonNode setup(Account caller, String path, Object body) throws Exception {
        return api(caller, "POST", path, body, 201);
    }

    private JsonNode apiCase(String label, Account caller, String method, String path, Object body, int status) throws Exception {
        JsonNode result = api(caller, method, path, body, status);
        mark(label + " HTTP " + status, true);
        return result;
    }

    private JsonNode api(Account caller, String method, String path, Object body, int expected) throws Exception {
        Map<String, String> headers = new HashMap<>();
        if (caller != null) {
            headers.put("Authorization", "Bearer " + caller.token());
        }
        byte[] bytes = null;
        if (body != null) {
            bytes = json.writeValueAsBytes(body);
            headers.put("Content-Type", "application/json");
        }
        Raw result = curl(origin + path, method, bytes, headers);
        requests++;
        JsonNode envelope = result.bytes().length == 0 ? null : json.readTree(result.bytes());
        if (result.status() != expected) {
            System.err.println("API mismatch: expected=" + expected + " actual=" + result.status()
                    + " code=" + safeCode(envelope));
        }
        require(result.status() == expected, "HTTP status mismatch");
        if (expected == 204) {
            require(envelope == null, "204 body must be empty");
            return null;
        }
        // Existing Clan/FamilyTree create endpoints use HTTP 201 with ApiResponse.success (body 200).
        boolean legacyCreate = expected == 201 && (path.equals("/api/v1/clans")
                || path.matches("/api/v1/clans/[0-9]+/members") || path.equals("/api/v1/family-trees"));
        int envelopeStatus = legacyCreate ? 200 : expected;
        require(envelope != null && envelope.isObject() && envelope.path("status").intValue() == envelopeStatus,
                "Response envelope mismatch expected=" + envelopeStatus
                        + " actual=" + (envelope == null ? "NONE" : envelope.path("status").asInt()));
        if (path.contains("/events")) {
            require(result.header("cache-control").contains("no-store"), "Private cache policy missing");
        }
        if (expected >= 400) {
            require(!envelope.has("data") && !envelope.toString().contains("email")
                    && !envelope.toString().contains("phone") && !envelope.toString().contains("url")
                    && !envelope.toString().contains("Synthetic"), "Error disclosed private data");
            return envelope;
        }
        return envelope.path("data");
    }

    private Raw storageCase(String label, String url, String method, byte[] body, Map<String, String> headers,
            int expected, byte[] expectedBytes) throws Exception {
        Raw result = curl(url, method, body, headers);
        requests++;
        require(result.status() == expected, label + " HTTP expected=" + expected + " actual=" + result.status());
        if (expectedBytes != null) {
            require(MessageDigest.isEqual(MessageDigest.getInstance("SHA-256").digest(result.bytes()),
                    MessageDigest.getInstance("SHA-256").digest(expectedBytes)), "Downloaded byte hash mismatch");
            require(result.header("content-type").equals("image/png")
                    && result.header("content-disposition").equals("attachment"), "Download metadata mismatch");
        }
        if (expected == 403) {
            require(!Arrays.equals(result.bytes(), PNG) && !xmlCode(result.bytes()).isEmpty(), "Denied storage leaked image");
        }
        mark(label + " HTTP " + expected, true);
        return result;
    }

    private static Raw curl(String url, String method, byte[] bytes, Map<String, String> headers) throws Exception {
        URI target = URI.create(url);
        require("http".equals(target.getScheme()) && "127.0.0.1".equals(target.getHost()), "Only loopback HTTP permitted");
        Path directory = Files.createTempDirectory("vietlineage-media02-curl-");
        Path body = directory.resolve("body.bin");
        Path response = directory.resolve("response.bin");
        Path responseHeaders = directory.resolve("headers.txt");
        Process process = null;
        try {
            List<String> command = new ArrayList<>(List.of("curl.exe", "-sS", "--noproxy", "*", "--connect-timeout", "5",
                    "--max-time", "30", "-X", method, "-o", response.toString(), "-D", responseHeaders.toString(),
                    "-w", "%{http_code}", "--config", "-"));
            if (bytes != null) {
                Files.write(body, bytes);
                command.addAll(List.of("--data-binary", "@" + body));
            }
            process = new ProcessBuilder(command).start();
            // Bearer tokens AND signed URLs stay out of command lines and credential files.
            StringBuilder config = new StringBuilder("url = \"").append(url).append("\"\n");
            headers.forEach((key, value) -> {
                require(!key.contains("\n") && !value.contains("\n") && !value.contains("\""), "Unsafe curl header");
                config.append("header = \"").append(key).append(": ").append(value).append("\"\n");
            });
            try (var input = process.getOutputStream()) {
                input.write(config.toString().getBytes(StandardCharsets.UTF_8));
            }
            require(process.waitFor(35, TimeUnit.SECONDS) && process.exitValue() == 0, "curl transport failed");
            int status = Integer.parseInt(new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8).trim());
            return new Raw(status, Files.readAllBytes(response), Files.readString(responseHeaders));
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
            Files.deleteIfExists(body);
            Files.deleteIfExists(response);
            Files.deleteIfExists(responseHeaders);
            Files.deleteIfExists(directory);
        }
    }

    private static String xmlCode(byte[] bytes) {
        try {
            DocumentBuilderFactory factory = DocumentBuilderFactory.newInstance();
            factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true);
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_DTD, "");
            factory.setAttribute(XMLConstants.ACCESS_EXTERNAL_SCHEMA, "");
            var document = factory.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
            var codes = document.getElementsByTagName("Code");
            return codes.getLength() == 1 ? codes.item(0).getTextContent() : "";
        } catch (Exception failure) {
            return "";
        }
    }

    private String safeCode(JsonNode envelope) {
        String code = envelope == null ? "NONE" : envelope.path("errorCode").asText("NONE");
        return code.matches("[A-Z_]{1,80}") ? code : "REDACTED";
    }

    private String objectKey(String url, String prefix) {
        String key = URI.create(url).getPath().substring(("/" + PRIVATE_BUCKET + "/").length());
        require(key.startsWith(prefix) && key.endsWith(".png"), "Object namespace mismatch");
        return key;
    }

    private boolean safeList(JsonNode page, long asset) {
        Set<String> fields = Set.of("id", "mediaType", "mimeType", "fileSize", "createdAt");
        require(page.path("totalElements").longValue() == 1 && page.path("content").size() == 1
                && page.at("/content/0/id").longValue() == asset, "List/count ACL mismatch");
        page.at("/content/0").fieldNames().forEachRemaining(field -> require(fields.contains(field), "Unsafe metadata field"));
        return true;
    }

    private long count(String sql) throws Exception {
        try (var connection = database.getConnection(); var statement = connection.createStatement();
                var rows = statement.executeQuery(sql)) {
            require(rows.next(), "Missing database assertion row");
            return rows.getLong(1);
        }
    }

    private void mark(String label, boolean condition) {
        require(condition, label);
        System.out.println("MEDIA-LIVE-" + String.format("%02d", ++passed) + " | " + label + " | data=PASS | PASS");
    }

    private static void require(boolean condition, String label) {
        if (!condition) {
            // These labels are entirely authored by the test, not provider/user data.
            System.err.println("ASSERTION FAIL: " + label);
            throw new AssertionError(label);
        }
    }

    private record Account(long id, String token) { }
    private record FileLink(String url, Instant expiresAt, Map<String, String> headers) { }
    private record Raw(int status, byte[] bytes, String headers) {
        String header(String name) {
            return headers.lines().filter(line -> line.toLowerCase(Locale.ROOT).startsWith(name.toLowerCase(Locale.ROOT) + ":"))
                    .reduce((first, last) -> last).map(line -> line.substring(line.indexOf(':') + 1).trim()).orElse("");
        }
    }

    /** Observes real service calls, no stubs: independent connections prove reservation visibility after commit. */
    static final class ObservedStorage implements StorageService {
        private final StorageService delegate;
        private final DataSource database;
        private final AtomicInteger uploads = new AtomicInteger();
        private final AtomicInteger seals = new AtomicInteger();
        private final AtomicInteger downloads = new AtomicInteger();

        ObservedStorage(StorageService delegate, DataSource database) {
            this.delegate = delegate;
            this.database = database;
        }

        @Override
        public PresignedUploadResponse generatePresignedUploadUrl(Long userId, PresignedUploadRequest request) {
            return delegate.generatePresignedUploadUrl(userId, request);
        }

        @Override
        public PrivateMediaFileResponse privateMediaUpload(String key, String mime, long size) {
            observe(key, "PENDING");
            uploads.incrementAndGet();
            return delegate.privateMediaUpload(key, mime, size);
        }

        @Override
        public String sealPrivateMedia(String source, String sealed, String mime, long size) {
            observe(source, "VERIFYING");
            seals.incrementAndGet();
            return delegate.sealPrivateMedia(source, sealed, mime, size);
        }

        @Override
        public PrivateMediaFileResponse privateMediaDownload(String key) {
            require(!TransactionSynchronizationManager.isActualTransactionActive(), "Download storage inside transaction");
            downloads.incrementAndGet();
            return delegate.privateMediaDownload(key);
        }

        @Override
        public PrivateMediaFileResponse mediaAssetDownload(String storedUrl, Long uploaderId) {
            return delegate.mediaAssetDownload(storedUrl, uploaderId);
        }

        @Override
        public PrivateMediaFileResponse websiteMediaUpload(String key, String contentType, long size) {
            return delegate.websiteMediaUpload(key, contentType, size);
        }

        @Override
        public String sealWebsiteMedia(String sourceKey, String sealedKey, String contentType, long size) {
            return delegate.sealWebsiteMedia(sourceKey, sealedKey, contentType, size);
        }

        @Override
        public PrivateMediaFileResponse websiteMediaDownload(String key, String contentType, boolean inline) {
            return delegate.websiteMediaDownload(key, contentType, inline);
        }

        private void observe(String key, String status) {
            require(!TransactionSynchronizationManager.isActualTransactionActive(), "Upload/seal storage inside transaction");
            try (var connection = database.getConnection(); var statement = connection.prepareStatement(
                    "select status,claim_token from event_media_uploads where source_key=?")) {
                statement.setString(1, key);
                try (var rows = statement.executeQuery()) {
                    require(rows.next() && status.equals(rows.getString(1)), "Reservation not committed before provider");
                    require(!status.equals("VERIFYING") || rows.getString(2) != null, "Committed claim token absent");
                }
            } catch (Exception failure) {
                throw new AssertionError("Independent reservation observation failed");
            }
        }
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class Providers {
        @Bean
        @Primary
        ObservedStorage mediaLiveStorage(@Qualifier("s3StorageServiceImpl") StorageService real, DataSource database) {
            return new ObservedStorage(real, database);
        }

        @Bean
        @Primary
        MailService mediaLiveMail() { return mock(MailService.class); }

        @Bean
        @Primary
        TwilioVerifyClient mediaLiveTwilio() { return mock(TwilioVerifyClient.class); }

        @Bean
        @Primary
        GoongMapsService mediaLiveGoong() { return mock(GoongMapsService.class); }

        @Bean
        @Primary
        EvidenceFileStorage mediaLiveEvidence() { return mock(EvidenceFileStorage.class); }
    }
}
