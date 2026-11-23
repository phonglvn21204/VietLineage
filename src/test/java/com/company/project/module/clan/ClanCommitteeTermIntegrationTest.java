package com.company.project.module.clan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanCommitteeMembership;
import com.company.project.module.clan.entity.ClanCommitteeTerm;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.clan.enums.CommitteePosition;
import com.company.project.module.clan.repository.ClanCommitteeMembershipRepository;
import com.company.project.module.clan.repository.ClanCommitteeTermRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;

import java.time.LocalDate;
import java.util.List;

@SpringBootTest
@AutoConfigureMockMvc
class ClanCommitteeTermIntegrationTest extends GenealogyTestFixture {

    @Autowired
    private ClanCommitteeTermRepository termRepository;

    @Autowired
    private ClanCommitteeMembershipRepository committeeMembershipRepository;

    private Clan clan;
    private FamilyTree tree;
    private FamilyMember ancestorMember;
    private FamilyMember currentMember;
    private User livingUser;

    @BeforeEach
    void setUp() {
        User owner = newUser();
        clan = newClan(owner);
        tree = newTree(clan);
        ancestorMember = newMember(tree, "Cụ Khởi Tổ Đời 1");
        currentMember = newMember(tree, "Bác Trưởng Tộc Đời 14");
        livingUser = newUser();
    }

    @Test
    void shouldPersistTermWithPastAndCurrentStatus() {
        ClanCommitteeTerm pastTerm = termRepository.saveAndFlush(ClanCommitteeTerm.builder()
                .clan(clan)
                .termName("Khóa I (1990 - 1995)")
                .termStartDate(LocalDate.of(1990, 1, 1))
                .termEndDate(LocalDate.of(1995, 12, 31))
                .status(ClanTermStatus.PAST)
                .description("Nhiệm kỳ đầu tiên ghi nhận trong gia phả")
                .build());

        ClanCommitteeTerm currentTerm = termRepository.saveAndFlush(ClanCommitteeTerm.builder()
                .clan(clan)
                .termName("Khóa VII (2025 - 2030)")
                .termStartDate(LocalDate.of(2025, 1, 1))
                .termEndDate(LocalDate.of(2030, 12, 31))
                .status(ClanTermStatus.CURRENT)
                .description("Nhiệm kỳ đương nhiệm của dòng họ")
                .build());

        assertThat(pastTerm.getId()).isNotNull();
        assertThat(pastTerm.isCurrent()).isFalse();

        assertThat(currentTerm.getId()).isNotNull();
        assertThat(currentTerm.isCurrent()).isTrue();

        List<ClanCommitteeTerm> terms = termRepository.findByClanIdOrderByTermStartDateDesc(clan.getId());
        assertThat(terms).hasSize(2);
        assertThat(terms.get(0).getTermName()).isEqualTo("Khóa VII (2025 - 2030)");

        ClanCommitteeTerm foundCurrent = termRepository.findByClanIdAndStatus(clan.getId(), ClanTermStatus.CURRENT).orElseThrow();
        assertThat(foundCurrent.getId()).isEqualTo(currentTerm.getId());
        assertThat(termRepository.existsByClanIdAndStatus(clan.getId(), ClanTermStatus.CURRENT)).isTrue();
    }

    @Test
    void shouldSupportHistoricalMemberWithoutUserAccount() {
        ClanCommitteeTerm pastTerm = termRepository.saveAndFlush(ClanCommitteeTerm.builder()
                .clan(clan)
                .termName("Khóa I (1990 - 1995)")
                .termStartDate(LocalDate.of(1990, 1, 1))
                .termEndDate(LocalDate.of(1995, 12, 31))
                .status(ClanTermStatus.PAST)
                .build());

        // Historical ancestor in genealogy who had no User account (user == null)
        ClanCommitteeMembership historicalAssignment = committeeMembershipRepository.saveAndFlush(
                ClanCommitteeMembership.builder()
                        .term(pastTerm)
                        .familyMember(ancestorMember)
                        .user(null) // Nullable as required
                        .position(CommitteePosition.CLAN_HEAD)
                        .customPositionTitle("Tộc Trưởng Tiền Nhiệm")
                        .startDate(LocalDate.of(1990, 1, 1))
                        .endDate(LocalDate.of(1995, 12, 31))
                        .build());

        assertThat(historicalAssignment.getId()).isNotNull();
        assertThat(historicalAssignment.getUser()).isNull();
        assertThat(historicalAssignment.getFamilyMember().getId()).isEqualTo(ancestorMember.getId());
        assertThat(historicalAssignment.getPosition()).isEqualTo(CommitteePosition.CLAN_HEAD);
        assertThat(historicalAssignment.getCustomPositionTitle()).isEqualTo("Tộc Trưởng Tiền Nhiệm");

        List<ClanCommitteeMembership> assignments = committeeMembershipRepository.findByTermId(pastTerm.getId());
        assertThat(assignments).hasSize(1);
        assertThat(assignments.get(0).getFamilyMember().getFullName()).isEqualTo("Cụ Khởi Tổ Đời 1");
    }

    @Test
    void shouldSupportActiveMemberLinkedToUserAccount() {
        ClanCommitteeTerm currentTerm = termRepository.saveAndFlush(ClanCommitteeTerm.builder()
                .clan(clan)
                .termName("Khóa VII (2025 - 2030)")
                .termStartDate(LocalDate.of(2025, 1, 1))
                .termEndDate(LocalDate.of(2030, 12, 31))
                .status(ClanTermStatus.CURRENT)
                .build());

        // Active family member linked with living User account
        ClanCommitteeMembership activeAssignment = committeeMembershipRepository.saveAndFlush(
                ClanCommitteeMembership.builder()
                        .term(currentTerm)
                        .familyMember(currentMember)
                        .user(livingUser) // Attached living user
                        .position(CommitteePosition.TREASURER)
                        .customPositionTitle("Thủ Từ & Trưởng Ban Khánh Tiết")
                        .startDate(LocalDate.of(2025, 1, 1))
                        .endDate(LocalDate.of(2030, 12, 31))
                        .build());

        assertThat(activeAssignment.getId()).isNotNull();
        assertThat(activeAssignment.getUser()).isNotNull();
        assertThat(activeAssignment.getUser().getId()).isEqualTo(livingUser.getId());
        assertThat(activeAssignment.getPosition()).isEqualTo(CommitteePosition.TREASURER);

        var byUserPage = committeeMembershipRepository.findByUserId(livingUser.getId(), PageRequest.of(0, 10));
        assertThat(byUserPage.getTotalElements()).isEqualTo(1);
        assertThat(byUserPage.getContent().get(0).getId()).isEqualTo(activeAssignment.getId());

        var byFamilyMemberPage = committeeMembershipRepository.findByFamilyMemberId(currentMember.getId(), PageRequest.of(0, 10));
        assertThat(byFamilyMemberPage.getTotalElements()).isEqualTo(1);
    }

    @Test
    void shouldKeepTwoHistoricalAppointmentsForOnePersonInSameTerm() {
        ClanCommitteeTerm term = termRepository.saveAndFlush(ClanCommitteeTerm.builder()
                .clan(clan)
                .termName("Khóa II (1995 - 2000)")
                .status(ClanTermStatus.PAST)
                .build());

        committeeMembershipRepository.saveAndFlush(ClanCommitteeMembership.builder()
                .term(term)
                .familyMember(ancestorMember)
                .position(CommitteePosition.CLAN_HEAD)
                .startDate(LocalDate.of(1995, 1, 1))
                .endDate(LocalDate.of(1996, 12, 31))
                .build());

        committeeMembershipRepository.saveAndFlush(ClanCommitteeMembership.builder()
                .term(term)
                .familyMember(ancestorMember)
                .position(CommitteePosition.DEPUTY_HEAD)
                .startDate(LocalDate.of(1997, 1, 1))
                .endDate(LocalDate.of(2000, 12, 31))
                .build());
        assertThat(committeeMembershipRepository.findByTermId(term.getId())).hasSize(2);
    }
}
