package com.company.project.module.moderation;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.entity.ReportHistory;
import com.company.project.module.moderation.repository.ReportRepository;
import com.company.project.module.moderation.repository.ReportHistoryRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionStatus;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

@Import(SyntheticReportPolicyConfiguration.class)
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
public abstract class ReportIntegrationFixture extends EventIntegrationFixture {
    protected static final String REPORT_TEXT = "SYNTHETIC-REPORT-PRIVATE-TEXT";
    protected static final String REVIEW_NOTE = "SYNTHETIC-INTERNAL-REVIEW-NOTE";
    @Autowired protected ReportRepository reports;
    @Autowired protected ReportHistoryRepository histories;
    @Autowired protected FamilyRelationshipRepository relationships;
    @Autowired protected SyntheticReportPolicyConfiguration.SyntheticPolicy reportPolicy;
    protected String reportBase;
    protected User sourceActor;

    @BeforeEach
    void reportFixture() {
        sourceActor = newUser();
        reportPolicy.reset(sourceActor.getId());
        reportBase = "/api/v1/clans/" + clan.getId() + "/reports";
    }

    protected Map<String, Object> memberTarget() {
        return Map.of("type", "FAMILY_MEMBER", "treeId", tree.getId(), "memberId", member.getId());
    }

    protected Map<String, Object> createBody(Map<String, Object> target) {
        String reason = switch (target.get("type").toString()) {
            case "FAMILY_MEMBER" -> "PROFILE_INACCURACY";
            case "FAMILY_RELATIONSHIP" -> "RELATIONSHIP_INACCURACY";
            default -> "CONTENT_INACCURACY";
        };
        return new LinkedHashMap<>(Map.of("requestId", UUID.randomUUID().toString(), "target", target,
                "reasonCode", reason, "description", REPORT_TEXT, "concernsOwner", false));
    }

    protected long submit() throws Exception {
        return submit(reader, createBody(memberTarget()));
    }

    protected long submit(User caller, Map<String, Object> body) throws Exception {
        return send(caller, "POST", reportBase, body, 201).at("/data/id").longValue();
    }

    protected String own(long id) {
        return "/api/v1/reports/me/" + id;
    }

    protected String managed(long id) {
        return reportBase + "/" + id;
    }

    protected JsonNode start(long id) throws Exception {
        return send(owner, "POST", managed(id) + "/start-review",
                Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 200).path("data");
    }

    protected Map<String, Object> rejection(long version, long targetVersion) {
        return Map.of("expectedVersion", version, "expectedTargetVersion", targetVersion,
                "decision", "REJECTED", "outcomeCode", "INSUFFICIENT_INFORMATION", "note", REVIEW_NOTE);
    }

    protected List<ReportHistory> history(long id) {
        return histories.findByReportIdOrderByIdAsc(id);
    }

    protected Report report(long id) {
        return reports.findById(id).orElseThrow();
    }

    protected long reportCount() {
        return new TransactionTemplate(transactions).execute(status ->
                em.createQuery("select count(r) from Report r where r.clanId=:clan", Long.class)
                        .setParameter("clan", clan.getId()).getSingleResult());
    }

    protected void receiptOnly(JsonNode node) {
        assertThat(node.has("id")).isTrue();
        assertThat(node.has("version")).isTrue();
        assertThat(node.has("status")).isTrue();
        assertThat(node.has("submittedAt")).isTrue();
        assertThat(node.has("updatedAt")).isTrue();
        assertThat(node.has("reviewAvailability")).isTrue();
        node.fieldNames().forEachRemaining(name -> assertThat(name).isIn("id", "version", "status",
                "submittedAt", "updatedAt", "reviewAvailability", "outcomeCode"));
        assertThat(node.toString()).doesNotContain(REPORT_TEXT, REVIEW_NOTE, "email", "phone", "reporterId",
                "requestFingerprint", "clanId", "targetId");
    }

    protected FamilyRelationship relationship() throws Exception {
        FamilyMember other = newMember(tree, "Synthetic other member");
        long id = send(owner, "POST", treeBase() + "/relationships", Map.of("fromMemberId", member.getId(),
                "toMemberId", other.getId(), "relationshipType", "SPOUSE", "partnershipState", "ACTIVE",
                "episode", "1", "sourceNote", "Synthetic relationship evidence", "status", "ACCEPTED"), 201).at("/data/id").longValue();
        return relationships.findById(id).orElseThrow();
    }

    protected long website(boolean published) throws Exception {
        String path = "/api/v1/clans/" + clan.getId() + "/website";
        long id = send(owner, "POST", path, Map.of("slug", "report-" + UUID.randomUUID().toString().substring(0, 8),
                "title", "Synthetic website", "description", "Synthetic description"), 201).at("/data/id").longValue();
        if (published) {
            send(owner, "POST", path + "/publish", Map.of("version", 0, "acknowledgeAudienceDisclosure", true), 200);
        }
        return id;
    }

    protected void pageSnapshotRace(PlatformTransactionManager manager, boolean ownerQueue) throws Exception {
        long id = submit();
        CountDownLatch selected = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger commits = new AtomicInteger();
        doAnswer(invocation -> {
            boolean pageTransaction = metadataPageTransaction();
            invocation.callRealMethod();
            TransactionStatus status = invocation.getArgument(0);
            if (pageTransaction && Thread.currentThread().getName().equals("report-page-snapshot")
                    && status.isNewTransaction() && commits.getAndIncrement() == 0) {
                selected.countDown();
                assertThat(release.await(25, TimeUnit.SECONDS)).isTrue();
            }
            return null;
        }).when(manager).commit(any(TransactionStatus.class));
        ExecutorService worker = Executors.newSingleThreadExecutor(runnable -> new Thread(runnable, "report-page-snapshot"));
        try {
            String url = ownerQueue ? reportBase + "?status=PENDING" : "/api/v1/reports/me?status=PENDING";
            var page = worker.submit(() -> http(ownerQueue ? owner : reader, "GET", url, null));
            assertThat(selected.await(20, TimeUnit.SECONDS)).isTrue();
            start(id);
            assertThat(report(id).getStatus().name()).isEqualTo("REVIEWING");
            release.countDown();
            HttpResult result = page.get(35, TimeUnit.SECONDS);
            assertThat(result.status()).isEqualTo(200);
            assertThat(result.body().at("/data/totalElements").longValue()).isEqualTo(1);
            assertThat(result.body().at("/data/content/0/status").asText()).isEqualTo("PENDING");
            assertThat(result.body().at("/data/content/0/version").longValue()).isZero();
            assertThat(report(id).getVersion()).isEqualTo(1);
            if (!ownerQueue) {
                receiptOnly(result.body().at("/data/content/0"));
            }
        } finally {
            release.countDown();
            worker.shutdownNow();
            assertThat(worker.awaitTermination(15, TimeUnit.SECONDS)).isTrue();
        }
    }

    protected boolean metadataPageTransaction() {
        return StackWalker.getInstance().walk(frames -> frames.anyMatch(frame ->
                frame.getClassName().equals("com.company.project.module.moderation.service.impl.ReportServiceImpl")
                        && frame.getMethodName().equals("page")));
    }
}
