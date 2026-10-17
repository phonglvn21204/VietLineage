package com.company.project.module.moderation;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.enums.ReportOrigin;
import com.company.project.module.moderation.enums.ReportStatus;
import com.company.project.module.moderation.repository.ReportRepository;
import com.company.project.module.moderation.support.ReportPages;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** Mapping/read tests roll back; they do not bypass native commit guards to assert feature success. */
@Transactional
class ReportRepositoryIntegrationTest extends EventIntegrationFixture {
    @Autowired private ReportRepository reports;

    @Test
    void mvpScopeFilteringCountAndRequestLookupDoNotExposeLegacyOrOtherReporters() {
        UUID key = UUID.randomUUID();
        Report a = pending(key, reader.getId());
        Report b = pending(UUID.randomUUID(), reader.getId());
        Long secondMember = newMember(tree, "Synthetic second target").getId();
        b.setTargetId(secondMember);
        b.setLiveMemberId(secondMember);
        b.setOpenTargetId(secondMember);
        reports.saveAndFlush(Report.builder().reporter(reader).targetType("LEGACY_UNKNOWN").targetId(1L).reason("Preserve").build());
        reports.saveAndFlush(a);
        reports.saveAndFlush(b);
        Report other = pending(key, owner.getId());
        reports.saveAndFlush(other);
        var page = reports.findByReporterIdAndRecordOrigin(reader.getId(), ReportOrigin.MVP, ReportPages.receipts(0, 20));
        assertThat(page.getTotalElements()).isEqualTo(2);
        assertThat(page.getContent()).extracting(Report::getId).containsExactly(b.getId(), a.getId());
        assertThat(reports.findByReporterIdAndRecordOrigin(reader.getId(), ReportOrigin.MVP, ReportPages.receipts(0, 1))
                .getContent()).extracting(Report::getId).containsExactly(b.getId());
        assertThat(reports.findByReporterIdAndRecordOrigin(reader.getId(), ReportOrigin.MVP, ReportPages.receipts(1, 1))
                .getContent()).extracting(Report::getId).containsExactly(a.getId());
        assertThat(reports.findByReporterIdAndRequestIdAndRecordOrigin(reader.getId(), key, ReportOrigin.MVP)).isPresent();
        assertThat(reports.findByIdAndReporterIdAndRecordOrigin(a.getId(), owner.getId(), ReportOrigin.MVP)).isEmpty();
        assertThat(a.getSubmittedAt()).isEqualTo(Instant.parse("2026-10-15T00:00:00Z"));
    }

    private Report pending(UUID key, Long reporterId) {
        return Report.builder().reporter(em.getReference(User.class, reporterId))
                .recordOrigin(ReportOrigin.MVP).targetType("FAMILY_MEMBER").targetId(member.getId())
                .reason("PROFILE_INACCURACY").description("Synthetic report details").status(ReportStatus.PENDING)
                .submittedAt(Instant.parse("2026-10-15T00:00:00Z")).changedAt(Instant.parse("2026-10-15T00:00:00Z"))
                .clanId(clan.getId()).treeId(tree.getId()).liveClanId(clan.getId()).liveTreeId(tree.getId())
                .liveMemberId(member.getId()).concernsOwner(false).requestId(key).requestFingerprint("a".repeat(64))
                .fingerprintVersion(1).fingerprintKeyId("synthetic").openTargetType("FAMILY_MEMBER").openTargetId(member.getId()).build();
    }
}
