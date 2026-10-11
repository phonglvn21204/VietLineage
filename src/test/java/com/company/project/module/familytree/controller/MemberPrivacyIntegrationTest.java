package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.common.exception.ServiceUnavailableException;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.MemberPrivacyRequestRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@SpringBootTest
@AutoConfigureMockMvc
class MemberPrivacyIntegrationTest extends GenealogyTestFixture {
    @Autowired MemberPrivacyRequestRepository requests;
    @Autowired MemberNameRepository names;
    @Autowired SourceEvidenceRepository evidence;
    @Autowired MemberAccountLinkRepository links;
    @Autowired FamilyRelationshipRepository edges;
    @Autowired TransactionTemplate tx;
    @Autowired EventRepository events;
    @MockBean EvidenceFileStorage files;
    User owner, reader, outsider;
    FamilyTree tree;
    FamilyMember member;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        outsider = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        member = newMember(tree, "Tên riêng cần xóa");
    }

    @Test
    void ordinaryReaderAndLegacyUserLinkCannotClaimAnotherIdentity() throws Exception {
        member.setUser(reader);
        member = members.saveAndFlush(member);
        submit(reader).andExpect(status().isForbidden());
        submit(outsider).andExpect(status().isForbidden());
        mvc.perform(
                        post(base())
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "memberId",
                                                        member.getId(),
                                                        "reason",
                                                        "Yêu cầu"))))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void confirmedSelfCanSubmitAndFollowRequestAfterMembershipIsBanned() throws Exception {
        link();
        tx.executeWithoutResult(
                s ->
                        memberships
                                .findByUserIdAndClanId(reader.getId(), tree.getClan().getId())
                                .orElseThrow()
                                .setStatus(MembershipStatus.BANNED));
        var p = created(reader);
        mvc.perform(
                        get(base() + "/" + p.get("id").asLong())
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isOk());
        mvc.perform(get(base()).header("Authorization", bearer(outsider)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(
                        get(base() + "/" + p.get("id").asLong())
                                .header("Authorization", bearer(outsider)))
                .andExpect(status().isNotFound());
        process(p, true, reader).andExpect(status().isForbidden());
    }

    @Test
    void removalClearsNamesDatesSearchEvidenceAndConsentAndCannotBeRestored() throws Exception {
        member.setBiography("Private biography");
        member.setDateOfBirth(LocalDate.of(1980, 1, 2));
        member = members.saveAndFlush(member);
        link();
        names.saveAndFlush(
                MemberName.builder()
                        .member(member)
                        .value("Alias unique")
                        .normalizedValue("alias unique")
                        .nameType("ALIAS")
                        .visibility(GenealogyVisibility.MEMBERS_ONLY)
                        .build());
        evidence.saveAndFlush(
                SourceEvidence.builder()
                        .familyMember(member)
                        .title("Private document")
                        .description("PII")
                        .sourceUrl("https://example.test/copy")
                        .build());
        var child = newMember(tree, "Other");
        var rawDate = GenealogyDate.exact(LocalDate.of(2000, 1, 1));
        rawDate.setRawText("Tên riêng trong nguồn thời gian");
        var edge =
                edges.saveAndFlush(
                        FamilyRelationship.builder()
                                .familyTree(tree)
                                .fromMember(member)
                                .toMember(child)
                                .relationshipType(RelationshipType.PARENT_CHILD)
                                .parentageKind(ParentageKind.BIOLOGICAL)
                                .parentRole(ParentRole.FATHER)
                                .status(RelationshipStatus.ACCEPTED)
                                .canonicalKey(
                                        "PARENT_CHILD:"
                                                + member.getId()
                                                + ":"
                                                + child.getId()
                                                + ":BIOLOGICAL")
                                .sourceNote("Private subject note")
                                .validFrom(rawDate)
                                .build());
        var p = created(reader);
        var event = events.saveAndFlush(Event.builder().clan(tree.getClan()).relatedMember(member)
                .name("Private fixture event").description("Private fixture description").build());
        var completed = response(process(p, true, owner).andExpect(status().isOk()));
        assertThat(completed.get("status").asText()).isEqualTo("COMPLETED");
        var fresh = members.findById(member.getId()).orElseThrow();
        assertThat(fresh.isArchived()).isTrue();
        assertThat(fresh.isDirectIdentifiersRemoved()).isTrue();
        assertThat(fresh.isErasurePending()).isFalse();
        assertThat(fresh.getFullName()).doesNotContain("Tên riêng");
        assertThat(fresh.getDateOfBirth()).isNull();
        assertThat(fresh.getBiography()).isNull();
        assertThat(fresh.getNormalizedName()).doesNotContain("ten rieng");
        assertThat(evidence.findByFamilyMemberId(member.getId()))
                .allSatisfy(
                        e -> {
                            assertThat(e.getDescription()).isNull();
                            assertThat(e.getSourceUrl()).isNull();
                        });
        assertThat(edges.findById(edge.getId()).orElseThrow().getValidFrom().getRawText()).isNull();
        var sanitizedEvent = events.findById(event.getId()).orElseThrow();
        assertThat(sanitizedEvent.getVersion()).isGreaterThan(event.getVersion());
        assertThat(sanitizedEvent.getName()).doesNotContain("Private fixture");
        assertThat(sanitizedEvent.getDescription()).isNull();
        assertThat(links.existsByConfirmedMemberId(member.getId())).isFalse();
        assertThat(
                        names.findAll().stream()
                                .anyMatch(n -> n.getMember().getId().equals(member.getId())))
                .isFalse();
        mvc.perform(
                        post("/api/v1/family-trees/"
                                        + tree.getId()
                                        + "/members/"
                                        + member.getId()
                                        + "/restore")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                Map.of("expectedVersion", fresh.getVersion()))))
                .andExpect(status().isConflict());
        mvc.perform(
                        get("/api/v1/family-trees/" + tree.getId() + "/members/search")
                                .header("Authorization", bearer(owner))
                                .param("q", "Tên riêng")
                                .param("includeArchived", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void externalCopiesRequireExplicitAttestationBeforeCompletion() throws Exception {
        member.setAvatarUrl("https://example.test/public.jpg");
        member = members.saveAndFlush(member);
        var p = created(owner);
        var held = response(process(p, false, owner).andExpect(status().isOk()));
        assertThat(held.get("status").asText()).isEqualTo("REQUIRES_MANUAL_REVIEW");
        assertThat(members.findById(member.getId()).orElseThrow().isErasurePending()).isTrue();
        var completed = response(process(held, true, owner).andExpect(status().isOk()));
        assertThat(completed.get("status").asText()).isEqualTo("COMPLETED");
        assertThat(members.findById(member.getId()).orElseThrow().getAvatarUrl()).isNull();
    }

    @Test
    void privateUrlsExpireBeforePurgeAndStorageFailureLeavesDurableRetryState() throws Exception {
        var source =
                evidence.saveAndFlush(
                        SourceEvidence.builder()
                                .familyMember(member)
                                .title("Document")
                                .fileVerifiedAt(LocalDateTime.now())
                                .build());
        source.setPrivateObjectKey("evidence/" + source.getId() + "/" + UUID.randomUUID() + ".pdf");
        source = evidence.saveAndFlush(source);
        var p = created(owner);
        var held = response(process(p, true, owner).andExpect(status().isOk()));
        assertThat(held.get("status").asText()).isEqualTo("PROCESSING");
        assertThat(held.get("purgeNotBefore").isNull()).isFalse();
        verifyNoInteractions(files);
        mvc.perform(
                        post("/api/v1/family-trees/"
                                        + tree.getId()
                                        + "/members/"
                                        + member.getId()
                                        + "/restore")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        json.writeValueAsString(
                                                Map.of(
                                                        "expectedVersion",
                                                        held.get("memberVersion").asLong()))))
                .andExpect(status().isConflict());
        tx.executeWithoutResult(
                s ->
                        requests.findById(p.get("id").asLong())
                                .orElseThrow()
                                .setPurgeNotBefore(LocalDateTime.now().minusSeconds(1)));
        held =
                response(
                        mvc.perform(
                                        get(base() + "/" + p.get("id").asLong())
                                                .header("Authorization", bearer(owner)))
                                .andExpect(status().isOk()));
        doThrow(new ServiceUnavailableException("Unavailable"))
                .when(files)
                .purgeEvidence(source.getId());
        process(held, true, owner).andExpect(status().isServiceUnavailable());
        var retry =
                response(
                        mvc.perform(
                                        get(base() + "/" + p.get("id").asLong())
                                                .header("Authorization", bearer(owner)))
                                .andExpect(status().isOk()));
        assertThat(retry.get("status").asText()).isEqualTo("PROCESSING");
        assertThat(members.findById(member.getId()).orElseThrow().isErasurePending()).isTrue();
        doNothing().when(files).purgeEvidence(source.getId());
        assertThat(
                        response(process(retry, true, owner).andExpect(status().isOk()))
                                .get("status")
                                .asText())
                .isEqualTo("COMPLETED");
        verify(files, times(2)).purgeEvidence(source.getId());
    }

    @Test
    void staleVersionDuplicateAndForeignTreeAreRejected() throws Exception {
        var p = created(owner);
        submit(owner).andExpect(status().isConflict());
        tx.executeWithoutResult(
                s -> members.findById(member.getId()).orElseThrow().setHometown("Changed"));
        process(p, true, owner).andExpect(status().isConflict());
        mvc.perform(
                        get("/api/v1/family-trees/"
                                        + newTree(newClan(owner)).getId()
                                        + "/privacy-requests/"
                                        + p.get("id").asLong())
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());
    }

    @Test
    void mismatchedLegacyObjectKeyCannotBeDeclaredDeleted() throws Exception {
        evidence.saveAndFlush(
                SourceEvidence.builder()
                        .familyMember(member)
                        .title("Wrong imported key")
                        .privateObjectKey("evidence/999999/" + UUID.randomUUID() + ".pdf")
                        .build());
        assertThat(
                        response(process(created(owner), true, owner).andExpect(status().isOk()))
                                .get("status")
                                .asText())
                .isEqualTo("REQUIRES_MANUAL_REVIEW");
        verifyNoInteractions(files);
    }

    @Test
    void crossTreeLegacyReferencesRequireManualReviewWithoutChangingTheOtherTree()
            throws Exception {
        var other = newMember(newTree(newClan(outsider)), "Foreign private profile");
        var edge =
                edges.saveAndFlush(
                        FamilyRelationship.builder()
                                .fromMember(member)
                                .toMember(other)
                                .relationshipType(RelationshipType.SPOUSE)
                                .status(RelationshipStatus.DISPUTED)
                                .description("Other owner's source")
                                .build());
        assertThat(
                        response(process(created(owner), true, owner).andExpect(status().isOk()))
                                .get("status")
                                .asText())
                .isEqualTo("REQUIRES_MANUAL_REVIEW");
        assertThat(edges.findById(edge.getId()).orElseThrow().getDescription())
                .isEqualTo("Other owner's source");
        verifyNoInteractions(files);
    }

    private void link() {
        links.saveAndFlush(
                MemberAccountLink.builder()
                        .familyTree(tree)
                        .member(member)
                        .targetUser(reader)
                        .proposedBy(owner)
                        .confirmedMember(member)
                        .confirmedUser(reader)
                        .status(AccountLinkStatus.CONFIRMED)
                        .build());
    }

    private String base() {
        return "/api/v1/family-trees/" + tree.getId() + "/privacy-requests";
    }

    private ResultActions submit(User user) throws Exception {
        return mvc.perform(
                post(base())
                        .header("Authorization", bearer(user))
                        .contentType("application/json")
                        .content(
                                json.writeValueAsString(
                                        Map.of(
                                                "memberId",
                                                member.getId(),
                                                "reason",
                                                "Gỡ thông tin định danh"))));
    }

    private JsonNode created(User user) throws Exception {
        return response(submit(user).andExpect(status().isCreated()));
    }

    private ResultActions process(JsonNode p, boolean external, User user) throws Exception {
        return mvc.perform(
                post(base() + "/" + p.get("id").asLong() + "/process")
                        .header("Authorization", bearer(user))
                        .contentType("application/json")
                        .content(
                                json.writeValueAsString(
                                        Map.of(
                                                "expectedVersion",
                                                p.get("version").asLong(),
                                                "expectedMemberVersion",
                                                p.get("memberVersion").asLong(),
                                                "externalCopiesHandled",
                                                external,
                                                "confirmation",
                                                "REMOVE_DIRECT_IDENTIFIERS"))));
    }

    private JsonNode response(ResultActions action) throws Exception {
        return json.readTree(action.andReturn().getResponse().getContentAsString()).get("data");
    }
}
