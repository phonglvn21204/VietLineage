package com.company.project.module.moderation;

import com.company.project.module.moderation.enums.ReportActorKind;
import com.company.project.module.moderation.enums.ReportProvenance;
import com.company.project.module.moderation.model.ReportActorEvidence;
import com.company.project.module.moderation.model.ReportAssessment;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.company.project.module.moderation.repository.ReportContextActorRepository;
import com.company.project.module.moderation.support.EnabledReportPolicy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;

class ReportOwnerReviewIntegrationTest extends ReportIntegrationFixture {
    @Autowired private EnabledReportPolicy enabledPolicy;
    @Autowired private ReportContextActorRepository contextActors;
    @SpyBean private SyntheticReportPolicyConfiguration.SyntheticPolicy assessmentPolicy;

    @BeforeEach
    void useRuntimeAssessment() {
        doAnswer(invocation -> enabledPolicy.assess(invocation.getArgument(0)))
                .when(assessmentPolicy).assess(any(ReportTargetSnapshot.class));
    }

    @Test
    void unrelatedOwnerCanReadStartAndConcludeWithoutChangingTheTarget() throws Exception {
        long id = submit();
        var detail = send(owner, "GET", managed(id), null, 200).path("data");
        assertThat(detail.path("reviewAvailability").asText()).isEqualTo("AVAILABLE");
        assertThat(detail.path("submittedContent").path("description").asText()).isEqualTo(REPORT_TEXT);
        assertThat(contextActors.findByHistoryReportIdOrderByIdAsc(id))
                .noneMatch(actor -> actor.getActor().getId().equals(owner.getId()));
        assertThat(start(id).path("status").asText()).isEqualTo("REVIEWING");
        assertThat(send(owner, "POST", managed(id) + "/conclusion", rejection(1, 0), 200)
                .at("/data/status").asText()).isEqualTo("REJECTED");
        assertThat(members.findById(member.getId()).orElseThrow().getVersion()).isZero();
    }

    @Test
    void ownerExplicitlyConcernedCannotReadOrReview() throws Exception {
        var body = createBody(memberTarget());
        body.put("concernsOwner", true);
        assertBlocked(submit(reader, body));
    }

    @Test
    void ownerCannotReviewTheirOwnSubmission() throws Exception {
        assertBlocked(submit(owner, createBody(memberTarget())));
    }

    @Test
    void ownerWhoPublishedTheTargetIsStillConflicted() throws Exception {
        website(true);
        assertBlocked(submit(reader, createBody(Map.of("type", "CLAN_WEBSITE"))));
    }

    @Test
    void alreadySealedOwnerEvidenceIsNotSilentlyRemovedByThePolicyFix() throws Exception {
        doAnswer(invocation -> {
            ReportTargetSnapshot target = invocation.getArgument(0);
            return new ReportAssessment(ReportProvenance.SUFFICIENT, "dev-report-policy-v1",
                    List.of(new ReportActorEvidence(owner.getId(), ReportActorKind.CONCERNED_OWNER,
                            "DEV_POLICY", target.id(), target.version(), "dev-report-policy-v1")));
        }).when(assessmentPolicy).assess(any(ReportTargetSnapshot.class));
        long id = submit();
        useRuntimeAssessment();
        assertBlocked(id);
        assertThat(contextActors.findByHistoryReportIdOrderByIdAsc(id))
                .anyMatch(actor -> "DEV_POLICY".equals(actor.getSourceKind()));
    }

    private void assertBlocked(long id) throws Exception {
        var detail = send(owner, "GET", managed(id), null, 200).path("data");
        assertThat(detail.path("reviewAvailability").asText()).isEqualTo("INDEPENDENT_REVIEW_REQUIRED");
        assertThat(detail.path("submittedContent").isNull() || !detail.has("submittedContent")).isTrue();
        error(owner, "POST", managed(id) + "/start-review",
                Map.of("expectedVersion", 0, "expectedTargetVersion", 0), 403, "REPORT_REVIEW_FORBIDDEN");
    }
}
