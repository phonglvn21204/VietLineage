package com.company.project.module.moderation;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.moderation.entity.ReportQuotaState;
import com.company.project.module.moderation.repository.ReportRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;

import java.util.Map;
import java.util.UUID;
import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class ReportDefaultPolicyIntegrationTest extends EventIntegrationFixture {
    @Autowired private ReportRepository reports;

    @BeforeEach
    void quotaFoundationForIsolatedH2Test() {
        tx(() -> {
            if (em.find(ReportQuotaState.class, (short) 1) == null) {
                ReportQuotaState state = new ReportQuotaState();
                state.setId((short) 1);
                state.setMode("CLOSED");
                state.setScopeEpoch(UUID.randomUUID());
                Instant now = Instant.now().truncatedTo(ChronoUnit.MICROS);
                state.setInitializedAt(now);
                state.setLastObservedAt(now);
                em.persist(state);
            }
        });
    }

    @Test
    void enabledRuntimePolicyAcceptsAuthorizedIntake() throws Exception {
        long before = reports.count();
        String url = "/api/v1/clans/" + clan.getId() + "/reports";
        var receipt = send(reader, "POST", url, Map.of("requestId", UUID.randomUUID().toString(),
                "target", Map.of("type", "FAMILY_MEMBER", "treeId", tree.getId(), "memberId", member.getId()),
                "reasonCode", "OTHER", "description", "Synthetic enabled intake", "concernsOwner", false), 201);
        assertThat(receipt.at("/data/status").asText()).isEqualTo("PENDING");
        assertThat(reports.count()).isEqualTo(before + 1);
    }

    @Test
    void ordinaryMemberStillCannotManageWhenIntakeIsEnabled() throws Exception {
        error(reader, "GET", "/api/v1/clans/" + clan.getId() + "/reports", null, 403, "REPORT_REVIEW_FORBIDDEN");
    }
}
