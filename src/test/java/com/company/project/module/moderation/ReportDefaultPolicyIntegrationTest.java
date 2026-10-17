package com.company.project.module.moderation;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.moderation.repository.ReportRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;

import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class ReportDefaultPolicyIntegrationTest extends EventIntegrationFixture {
    @Autowired private ReportRepository reports;

    @Test
    void approvedAuthenticationAndTargetDoNotEnableRealIntakeOrCreateRows() throws Exception {
        long before = reports.count();
        String url = "/api/v1/clans/" + clan.getId() + "/reports";
        error(reader, "POST", url, Map.of("requestId", UUID.randomUUID().toString(),
                "target", Map.of("type", "FAMILY_MEMBER", "treeId", tree.getId(), "memberId", member.getId()),
                "reasonCode", "OTHER", "description", "Synthetic policy gate", "concernsOwner", false),
                503, "REPORT_POLICY_UNAVAILABLE");
        assertThat(reports.count()).isEqualTo(before);
    }

    @Test
    void ordinaryMemberStillCannotManageEvenWhenIntakePolicyIsClosed() throws Exception {
        error(reader, "GET", "/api/v1/clans/" + clan.getId() + "/reports", null, 403, "REPORT_REVIEW_FORBIDDEN");
    }
}
