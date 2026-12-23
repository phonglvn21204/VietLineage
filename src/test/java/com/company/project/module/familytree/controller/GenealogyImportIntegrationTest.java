package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.company.project.common.time.BusinessTime;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.ChangeProposal;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.ChangeProposalStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.ProposalAction;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.ChangeProposalRepository;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.GenealogyImportMappingRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.MissingNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import com.company.project.module.familytree.enums.BranchStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

@SpringBootTest
@AutoConfigureMockMvc
class GenealogyImportIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyBranchRepository branches;
    @Autowired FamilyRelationshipRepository relationships;
    @Autowired SourceEvidenceRepository evidence;
    @Autowired GenealogyImportMappingRepository mappings;
    @Autowired SubscriptionSettingsRepository settings;
    @Autowired ClanWebsiteRepository websites;
    @Autowired MemberNameRepository aliasNames;
    @Autowired ChangeProposalRepository proposals;
    @Autowired SiblingOrderAssertionRepository orders;
    @Autowired EventRepository events;
    @Autowired JdbcTemplate importJdbc;
    private Map<String, List<Map<String, Object>>> importAuthorityBeforePlanning;
    User a, b, outsider;
    Clan clanA, clanB;
    FamilyTree treeA, treeB;
    FamilyMember target, source, child, remaining, secret;
    FamilyBranch sourceBranch, childBranch, targetBranch;
    SourceEvidence proof;
    final List<String> fields = List.of("fullName", "birthDate", "lifeStatus");

    @Test
    void statusPollReturnsOnlyVersionAndRequiresImportAccess() throws Exception {
        long id = ready(false);
        var status = send(get(base() + "/" + id + "/status"), a, null, 200);
        assertThat(status.path("id").asLong()).isEqualTo(id);
        assertThat(status.path("version").asLong()).isEqualTo(version(id));
        assertThat(status.path("status").asText()).isEqualTo("REVIEW");
        assertThat(status.has("manifest")).isFalse();
        assertThat(status.has("plan")).isFalse();
        send(get(base() + "/" + id + "/status"), outsider, null, 404);
    }

    @Test
    void draftSuggestsMatchingIdentityAndRequiresReviewBeforeBothOwnersConfirm() throws Exception {
        long id = ready(false);
        var draft = send(post(base() + "/" + id + "/draft"), a,
                Map.of("expectedVersion", version(id)), 200);
        assertThat(draft.at("/plan/review/suggestions/0/suggested").asBoolean()).isTrue();
        assertThat(draft.at("/plan/review/decisions/0/reviewed").asBoolean()).isFalse();
        var blockedPreview = preview(id);
        assertThat(blockedPreview.path("executable").asBoolean()).isFalse();
        assertThat(blockedPreview.path("blockers").toString()).contains("IMPORT_MATCH_REVIEW_REQUIRED");
        assertThat(blockedPreview.path("reusedPeople").asInt()).isEqualTo(1);
        send(post(base() + "/" + id + "/confirm"), a,
                Map.of("expectedVersion", version(id), "side", "TARGET", "previewHash", blockedPreview.path("hash").asText()), 409);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", version(id), "decisions",
                List.of(Map.of("sourceId", source.getId(), "targetId", target.getId(), "reviewed", true))), 200);
        var refreshed = read(id, b);
        assertThat(refreshed.at("/plan/review/decisions/0/reviewed").asBoolean()).isTrue();
        assertThat(refreshed.at("/plan/members/0/identityEvidenceIds")).isEmpty();
        var result = preview(id);
        assertThat(result.path("executable").asBoolean()).withFailMessage(result.toString()).isTrue();
        execute(id, result.path("hash").asText(), 409);
        confirm(id, a, "TARGET", result.path("hash").asText());
        confirm(id, b, "SOURCE", result.path("hash").asText());
        assertThat(execute(id, result.path("hash").asText(), 200).path("status").asText()).isEqualTo("COMPLETED");
        assertThat(targetId(id, "MEMBER", source.getId())).isEqualTo(target.getId());
    }

    @Test
    void draftFlagsConflictingBirthYearAndCanKeepPeopleDistinct() throws Exception {
        target.setDateOfBirth(LocalDate.of(1973, 1, 1));
        members.saveAndFlush(target);
        long id = ready(false);
        var draft = send(post(base() + "/" + id + "/draft"), a,
                Map.of("expectedVersion", version(id)), 200);
        assertThat(draft.at("/plan/review/suggestions/0/suggested").asBoolean()).isFalse();
        assertThat(draft.at("/plan/review/suggestions/0/conflicts").toString()).contains("BIRTH_CONFLICT");
        assertThat(draft.at("/plan/review/decisions/0/targetId").isNull()).isTrue();
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", version(id), "decisions",
                List.of(Map.of("sourceId", source.getId(), "reviewed", true))), 200);
        var result = preview(id);
        assertThat(result.path("executable").asBoolean()).withFailMessage(result.toString()).isTrue();
        assertThat(result.path("reusedPeople").asInt()).isZero();
        assertThat(result.path("newPeople").asInt()).isEqualTo(2);
    }

    @Test
    void draftRejectsOtherOwnerUndisclosedTargetAndDuplicateMapping() throws Exception {
        long id = ready(false);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", version(id), "review", Map.of()), 400);
        send(post(base() + "/" + id + "/draft"), b, Map.of("expectedVersion", version(id)), 403);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", version(id), "decisions",
                List.of(Map.of("sourceId", source.getId(), "targetId", secret.getId(), "reviewed", true))), 400);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", version(id), "decisions",
                List.of(Map.of("sourceId", source.getId(), "targetId", target.getId(), "reviewed", true),
                        Map.of("sourceId", child.getId(), "targetId", target.getId(), "reviewed", true))), 409);
    }

    @Test
    void draftBoundsGeneratedBranchNameForLongRootNames() throws Exception {
        source.setFullName("Nguyễn " + "An ".repeat(45));
        members.saveAndFlush(source);
        long id = ready(false);
        var draft = send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", version(id)), 200);
        assertThat(draft.at("/plan/branch/name").asText()).hasSize(120);
        assertThat(draft.at("/plan/branch/name").asText()).startsWith("Chi Nguyễn ");
        assertThat(draft.at("/plan/branch/rootSourceMemberId").asLong()).isEqualTo(source.getId());
    }

    @Test
    void malformedDraftDoesNotPersistUnreadablePlacement() throws Exception {
        long id = ready(false);
        long before = version(id);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", before, "visibility", "PUBLIC"), 400);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", before, "branchName", " "), 400);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", before, "branchName", "x".repeat(121)), 400);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", before, "decisions", List.of(Map.of("reviewed", true))), 400);
        assertThat(version(id)).isEqualTo(before);
    }

    @Test
    void editingDraftInvalidatesPreviousConfirmationsAndOldVersion() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        long oldVersion = version(id);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", oldVersion), 200);
        var item = read(id, a);
        assertThat(item.path("sourceConfirmed").asBoolean()).isFalse();
        assertThat(item.path("targetConfirmed").asBoolean()).isFalse();
        execute(id, hash, 409);
        send(post(base() + "/" + id + "/draft"), a, Map.of("expectedVersion", oldVersion), 409);
    }

    @ParameterizedTest
    @ValueSource(strings = {"wrong-source", "wrong-target", "missing-reason", "blank-reason"})
    void aDistinctPersonDecisionMustIdentifyTheExactDuplicatePairAndExplainIt(String invalid)
            throws Exception {
        long id = ready(false);
        var plan = newRootPlan(id, "UNRESOLVED");
        Map<String, Object> distinct = new HashMap<>();
        distinct.put("sourceId", invalid.equals("wrong-source") ? child.getId() : source.getId());
        distinct.put("targetId", invalid.equals("wrong-target") ? secret.getId() : target.getId());
        if (!invalid.equals("missing-reason")) {
            distinct.put("reason", invalid.equals("blank-reason") ? "  " : "Different recorded people");
        }
        plan.put("distinctPairs", List.of(distinct));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = assertBlockedImportPlan(id,
                "DUPLICATE_DECISION_REQUIRED:" + source.getId() + ":" + target.getId());

        JsonNode pair = result.path("comparison").path("duplicatePairs").get(0);
        assertThat(result.path("comparison").path("duplicatePairs")).hasSize(1);
        assertThat(pair.path("sourceId").asLong()).isEqualTo(source.getId());
        assertThat(pair.path("targetId").asLong()).isEqualTo(target.getId());
        assertThat(result.path("newPeople").asInt()).isEqualTo(2);
        assertThat(result.path("reusedPeople").asInt()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "blank"})
    void sharedEvidenceDoesNotReplaceTheExplanationForAnAdditionalReusedIdentity(String reason)
            throws Exception {
        long id = ready(false);
        discloseTargets(id, List.of(target.getId(), secret.getId()));
        var plan = planBody(id, false);
        var reused = new HashMap<>(reuseMember(child, secret));
        if (reason.equals("missing")) {
            reused.remove("identityReason");
        } else {
            reused.put("identityReason", "  ");
        }
        ((List<Map<String, Object>>) plan.get("members")).set(1, reused);
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = assertBlockedImportPlan(id, "IDENTITY_EVIDENCE_REQUIRED:" + child.getId());

        assertThat(result.path("evidence").asInt()).isEqualTo(1);
        assertThat(result.path("newPeople").asInt()).isZero();
        assertThat(result.path("reusedPeople").asInt()).isEqualTo(2);
    }

    @Test
    void convergingDestinationAncestryCannotInventAPathToTheImportedBranchRoot() throws Exception {
        FamilyMember left = newMember(treeA, "Left ancestor " + UUID.randomUUID());
        FamilyMember right = newMember(treeA, "Right ancestor " + UUID.randomUUID());
        FamilyMember sharedDescendant = newMember(treeA, "Shared descendant " + UUID.randomUUID());
        acceptedParent(secret, left, treeA);
        acceptedParent(secret, right, treeA);
        acceptedParent(left, sharedDescendant, treeA);
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(treeA)
                .fromMember(right).toMember(sharedDescendant).relationshipType(RelationshipType.PARENT_CHILD)
                .parentageKind(ParentageKind.BIOLOGICAL).parentRole(ParentRole.MOTHER)
                .status(RelationshipStatus.ACCEPTED).sourceNote("Independent maternal record")
                .canonicalKey("PARENT_CHILD:" + right.getId() + ":" + sharedDescendant.getId()
                        + ":BIOLOGICAL").build());
        FamilyBranch unrelatedParent = branch(treeA, secret, null);
        long id = ready(false);
        var plan = newRootPlan(id, "UNRESOLVED");
        plan.put("branch", Map.of("rootSourceMemberId", source.getId(),
                "parentBranchId", unrelatedParent.getId(), "name", "Proposed unrelated branch"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = assertBlockedImportPlan(id, "BRANCH_ROOT_NOT_DESCENDANT");

        JsonNode projected = projectedBySource(result, "branches", sourceBranch.getId());
        assertThat(projected.path("root").asLong()).isEqualTo(-source.getId());
        assertThat(projected.path("parentTargetId").asLong()).isEqualTo(unrelatedParent.getId());
        assertThat(result.path("relationships").asInt()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"parent-role", "start-date", "end-date"})
    void matchingRelationshipIdentityCannotOverwriteConflictingAcceptedFacts(String conflict)
            throws Exception {
        FamilyRelationship original = sourceParentEdge();
        original.setValidFrom(GenealogyDate.exact(LocalDate.of(2000, 1, 1)));
        original.setValidUntil(GenealogyDate.exact(LocalDate.of(2010, 1, 1)));
        relationships.saveAndFlush(original);
        acceptedParent(target, secret, treeA);
        FamilyRelationship existing = relationships
                .findByFamilyTreeIdAndStatus(treeA.getId(), RelationshipStatus.ACCEPTED).get(0);
        existing.setValidFrom(GenealogyDate.exact(LocalDate.of(
                conflict.equals("start-date") ? 2001 : 2000, 1, 1)));
        existing.setValidUntil(GenealogyDate.exact(LocalDate.of(
                conflict.equals("end-date") ? 2011 : 2010, 1, 1)));
        existing.setParentRole(conflict.equals("parent-role") ? ParentRole.MOTHER : ParentRole.FATHER);
        relationships.saveAndFlush(existing);
        long id = ready(false);
        savePlanReusingChild(id);

        JsonNode result = assertBlockedImportPlan(id, "RELATIONSHIP_FACT_CONFLICT");

        JsonNode projected = result.path("projection").path("relationships").get(0);
        assertThat(projected.path("sourceId").asLong()).isEqualTo(original.getId());
        assertThat(projected.path("reuseId").asLong()).isEqualTo(existing.getId());
        assertThat(projected.path("parentRole").asText()).isEqualTo(existing.getParentRole().name());
        assertThat(projected.path("validFrom").path("year").asInt())
                .isEqualTo(existing.getValidFrom().getYear());
        assertThat(projected.path("validUntil").path("year").asInt())
                .isEqualTo(existing.getValidUntil().getYear());
    }

    @ParameterizedTest
    @EnumSource(value = RelationshipType.class, names = {"SPOUSE", "PARTNER"})
    void partnershipStateConflictCannotReplaceTheDestinationEpisode(RelationshipType type)
            throws Exception {
        FamilyRelationship original = acceptedPartnership(source, remaining, treeB, type,
                PartnershipState.ACTIVE);
        FamilyRelationship existing = acceptedPartnership(target, secret, treeA, type,
                PartnershipState.ENDED);
        long id = ready(false);
        discloseTargets(id, List.of(target.getId(), secret.getId()));
        var plan = planBody(id, false);
        ((List<Map<String, Object>>) plan.get("members")).add(reuseMember(remaining, secret));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = assertBlockedImportPlan(id, "RELATIONSHIP_FACT_CONFLICT");

        JsonNode relation = projectedBySource(result, "relationships", original.getId());
        assertThat(relation.path("reuseId").asLong()).isEqualTo(existing.getId());
        assertThat(relation.path("partnershipState").asText()).isEqualTo("ENDED");
        assertThat(relationships.findById(original.getId()).orElseThrow().getPartnershipState())
                .isEqualTo(PartnershipState.ACTIVE);
    }

    @ParameterizedTest
    @EnumSource(value = RelationshipType.class, names = {"SPOUSE", "PARTNER"})
    void newPartnershipNormalizesTemporaryAndPersistedEndpointsWithoutChangingSourceFacts(
            RelationshipType type) throws Exception {
        FamilyRelationship original = acceptedPartnership(source, remaining, treeB, type,
                PartnershipState.ACTIVE);
        original.setDescription("Source-only partnership narrative");
        original = relationships.saveAndFlush(original);
        long originalVersion = original.getVersion();
        long id = ready(false);
        var plan = planBody(id, false);
        ((List<Map<String, Object>>) plan.get("members"))
                .add(Map.of("sourceId", remaining.getId()));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode preview = assertExecutableImportPreview(id);
        JsonNode projected = projectedBySource(preview, "relationships", original.getId());
        assertThat(projected.path("from").asLong()).isEqualTo(-remaining.getId());
        assertThat(projected.path("to").asLong()).isEqualTo(target.getId());
        assertThat(projected.path("reuseId").asLong()).isZero();
        assertThat(projected.path("episode").asText()).isEqualTo("documented-partnership");
        assertThat(preview.toString()).doesNotContain("Source-only partnership narrative");
        execute(id, approved(id), 200);

        long importedPartner = targetId(id, "MEMBER", remaining.getId());
        FamilyRelationship copied = relationships.findById(
                targetId(id, "RELATIONSHIP", original.getId())).orElseThrow();
        assertThat(copied.getFromMember().getId()).isEqualTo(target.getId());
        assertThat(copied.getToMember().getId()).isEqualTo(importedPartner);
        assertThat(copied.getFamilyTree().getId()).isEqualTo(treeA.getId());
        assertThat(copied.getCanonicalKey()).isEqualTo(type + ":" + target.getId() + ":"
                + importedPartner + ":documented-partnership");
        assertThat(copied.getPartnershipState()).isEqualTo(PartnershipState.ACTIVE);
        assertThat(copied.getDescription()).isNull();
        assertThat(copied.getSourceNote()).isEqualTo(
                "Genealogy import " + id + ", relationship " + original.getId());
        FamilyRelationship unchanged = relationships.findById(original.getId()).orElseThrow();
        assertThat(unchanged.getVersion()).isEqualTo(originalVersion);
        assertThat(unchanged.getFromMember().getId()).isEqualTo(source.getId());
        assertThat(unchanged.getToMember().getId()).isEqualTo(remaining.getId());
        assertThat(unchanged.getDescription()).isEqualTo("Source-only partnership narrative");
        assertImportDidNotGrantClanAuthority();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void nestedBranchReuseKeepsItsExistingParentNameAndRelationship(boolean hasParent)
            throws Exception {
        acceptedParent(target, secret, treeA);
        FamilyRelationship existingEdge = relationships
                .findByFamilyTreeIdAndStatus(treeA.getId(), RelationshipStatus.ACCEPTED).get(0);
        long edgeVersion = existingEdge.getVersion();
        FamilyBranch nested = branch(treeA, secret, hasParent ? targetBranch : null);
        long branchVersion = nested.getVersion();
        String destinationName = nested.getName();
        long id = ready(false);
        savePlanReusingChild(id);

        JsonNode result = assertExecutableImportPreview(id);
        JsonNode projected = projectedBySource(result, "branches", childBranch.getId());
        assertThat(projected.path("reuseId").asLong()).isEqualTo(nested.getId());
        assertThat(projected.path("parentTargetId").asLong())
                .isEqualTo(hasParent ? targetBranch.getId() : 0L);
        assertThat(projected.path("parentSourceId").asLong()).isZero();
        assertThat(projected.path("name").asText()).isEqualTo(childBranch.getName());
        assertThat(result.path("newPeople").asInt()).isZero();
        assertThat(result.path("reusedPeople").asInt()).isEqualTo(2);
        execute(id, approved(id), 200);

        assertThat(targetId(id, "BRANCH", childBranch.getId())).isEqualTo(nested.getId());
        assertThat(targetId(id, "RELATIONSHIP", sourceParentEdge().getId()))
                .isEqualTo(existingEdge.getId());
        FamilyBranch unchanged = branches.findById(nested.getId()).orElseThrow();
        assertThat(unchanged.getVersion()).isEqualTo(branchVersion);
        assertThat(unchanged.getName()).isEqualTo(destinationName);
        assertThat(unchanged.getParentBranch() == null ? null : unchanged.getParentBranch().getId())
                .isEqualTo(hasParent ? targetBranch.getId() : null);
        assertThat(relationships.findById(existingEdge.getId()).orElseThrow().getVersion())
                .isEqualTo(edgeVersion);
        assertImportDidNotGrantClanAuthority();
    }

    @Test
    void anArchivedNestedDestinationBranchCannotBeReactivatedByIdentityReuse() throws Exception {
        acceptedParent(target, secret, treeA);
        FamilyBranch nested = branch(treeA, secret, targetBranch);
        nested.setStatus(BranchStatus.ARCHIVED);
        branches.saveAndFlush(nested);
        long id = ready(false);
        savePlanReusingChild(id);

        JsonNode result = assertBlockedImportPlan(id, "ARCHIVED_BRANCH_ROOT_IN_USE");

        JsonNode projected = projectedBySource(result, "branches", childBranch.getId());
        assertThat(projected.path("reuseId").asLong()).isEqualTo(nested.getId());
        assertThat(projected.path("status").asText()).isEqualTo("ARCHIVED");
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void anExistingNonRootBranchMayOnlyKeepItsCurrentParent(boolean sameParent) throws Exception {
        FamilyBranch originalParent = branch(treeA, null, null);
        FamilyBranch requestedParent = sameParent ? originalParent : branch(treeA, null, null);
        targetBranch.setParentBranch(originalParent);
        targetBranch = branches.saveAndFlush(targetBranch);
        long branchVersion = targetBranch.getVersion();
        long id = ready(false);
        var plan = planBody(id, false);
        plan.put("branch", Map.of("rootSourceMemberId", source.getId(),
                "existingBranchId", targetBranch.getId(), "parentBranchId", requestedParent.getId()));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = sameParent ? assertExecutableImportPreview(id)
                : assertBlockedImportPlan(id, "EXISTING_BRANCH_PLACEMENT_UNCHANGED");

        JsonNode projected = projectedBySource(result, "branches", sourceBranch.getId());
        assertThat(projected.path("parentTargetId").asLong()).isEqualTo(originalParent.getId());
        if (sameParent) {
            execute(id, approved(id), 200);
            assertThat(targetId(id, "BRANCH", sourceBranch.getId())).isEqualTo(targetBranch.getId());
        }
        FamilyBranch unchanged = branches.findById(targetBranch.getId()).orElseThrow();
        assertThat(unchanged.getParentBranch().getId()).isEqualTo(originalParent.getId());
        assertThat(unchanged.getVersion()).isEqualTo(branchVersion);
        assertImportDidNotGrantClanAuthority();
    }

    @Test
    void archivedMetadataHierarchyImportsWithoutReactivatingHistoricalBranches() throws Exception {
        FamilyBranch historical = branch(treeB, null, sourceBranch);
        historical.setStatus(BranchStatus.ARCHIVED);
        historical = branches.saveAndFlush(historical);
        childBranch.setParentBranch(historical);
        childBranch.setStatus(BranchStatus.ARCHIVED);
        childBranch = branches.saveAndFlush(childBranch);
        long id = ready(false);

        JsonNode result = assertExecutableImportPreview(id);

        JsonNode projected = projectedBySource(result, "branches", childBranch.getId());
        assertThat(projected.path("parentSourceId").asLong()).isEqualTo(historical.getId());
        assertThat(projected.path("status").asText()).isEqualTo("ARCHIVED");
        assertThat(projectedBySource(result, "branches", historical.getId()).path("root").asLong())
                .isZero();
        execute(id, approved(id), 200);
        FamilyBranch copied = branches.findById(
                targetId(id, "BRANCH", childBranch.getId())).orElseThrow();
        assertThat(copied.getStatus()).isEqualTo(BranchStatus.ARCHIVED);
        assertThat(copied.getParentBranch().getId())
                .isEqualTo(targetId(id, "BRANCH", historical.getId()));
        FamilyBranch copiedParent = branches.findById(copied.getParentBranch().getId()).orElseThrow();
        assertThat(copiedParent.getStatus()).isEqualTo(BranchStatus.ARCHIVED);
        assertThat(copiedParent.getRootMember()).isNull();
        assertImportDidNotGrantClanAuthority();
    }

    @ParameterizedTest
    @EnumSource(BranchStatus.class)
    void excludingABranchRootKeepsActiveBranchConflictsVisibleAndArchivedHistoryAtSource(
            BranchStatus status) throws Exception {
        childBranch.setStatus(status);
        childBranch = branches.saveAndFlush(childBranch);
        long childVersion = child.getVersion();
        long childBranchVersion = childBranch.getVersion();
        long id = ready(false);
        send(put(base() + "/" + id + "/disclosure"), b,
                Map.of("expectedVersion", version(id), "side", "SOURCE", "fields", fields,
                        "evidenceIds", List.of(proof.getId()),
                        "excludedMemberIds", List.of(child.getId())), 200);
        disclose(id);
        var plan = planBody(id, false);
        ((List<Map<String, Object>>) plan.get("members")).remove(1);
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = status == BranchStatus.ACTIVE
                ? assertBlockedImportPlan(id, "SOURCE_BRANCH_ROOT_EXCLUDED")
                : assertExecutableImportPreview(id);

        assertThat(result.path("sourcePeople").asInt()).isEqualTo(1);
        assertThat(result.path("projection").path("branches")).hasSize(1);
        assertThat(result.path("comparison").path("source").findValuesAsText("id"))
                .containsExactly(source.getId().toString());
        if (status == BranchStatus.ARCHIVED) {
            execute(id, approved(id), 200);
            assertThat(mappings.findByImportIdOrderById(id))
                    .noneMatch(mapping -> "BRANCH".equals(mapping.getKind())
                            && childBranch.getId().equals(mapping.getSourceId()));
        }
        FamilyMember untouched = members.findById(child.getId()).orElseThrow();
        assertThat(untouched.getVersion()).isEqualTo(childVersion);
        assertThat(untouched.getImportedToTreeId()).isNull();
        assertThat(untouched.isArchived()).isFalse();
        FamilyBranch retained = branches.findById(childBranch.getId()).orElseThrow();
        assertThat(retained.getVersion()).isEqualTo(childBranchVersion);
        assertThat(retained.getStatus()).isEqualTo(status);
        assertImportDidNotGrantClanAuthority();
    }

    @ParameterizedTest
    @ValueSource(strings = {"older", "younger", "partnership"})
    void historicalSiblingOrderCannotSurviveWithoutBothDirectParentEdges(String changed)
            throws Exception {
        acceptedParent(source, remaining, treeB);
        SiblingOrderAssertion originalOrder = siblingOrder(source, child, remaining);
        childBranch.setParentBranch(null);
        branches.saveAndFlush(childBranch);
        FamilyRelationship edge = relationships
                .findByFamilyTreeIdAndStatus(treeB.getId(), RelationshipStatus.ACCEPTED).stream()
                .filter(row -> row.getToMember().getId()
                        .equals(changed.equals("older") ? child.getId() : remaining.getId()))
                .findFirst().orElseThrow();
        if (changed.equals("partnership")) {
            edge.setRelationshipType(RelationshipType.PARTNER);
            edge.setParentRole(null);
            edge.setParentageKind(null);
            edge.setPartnershipState(PartnershipState.ACTIVE);
            edge.setEpisode("reclassified-source-episode");
            edge.setCanonicalKey("PARTNER:" + source.getId() + ":" + remaining.getId()
                    + ":reclassified-source-episode");
        } else {
            edge.setStatus(RelationshipStatus.REJECTED);
            edge.setCanonicalKey(null);
        }
        relationships.saveAndFlush(edge);
        long id = ready(true);

        assertBlockedImportPlan(id, "SIBLING_ORDER_CONFLICT");

        SiblingOrderAssertion unchanged = orders.findById(originalOrder.getId()).orElseThrow();
        assertThat(unchanged.getVersion()).isEqualTo(originalOrder.getVersion());
        assertThat(unchanged.getOlderMember().getId()).isEqualTo(child.getId());
        assertThat(unchanged.getYoungerMember().getId()).isEqualTo(remaining.getId());
        assertThat(unchanged.getSourceNote()).isEqualTo("Documented sibling order");
    }

    @Test
    void convergingSiblingOrdersRemainAValidPartialOrderAndCopyEachAssertionOnce() throws Exception {
        FamilyMember third = newMember(treeB, "Third child " + UUID.randomUUID());
        FamilyMember fourth = newMember(treeB, "Fourth child " + UUID.randomUUID());
        acceptedParent(source, remaining, treeB);
        acceptedParent(source, third, treeB);
        acceptedParent(source, fourth, treeB);
        List<SiblingOrderAssertion> original = List.of(
                siblingOrder(source, child, remaining), siblingOrder(source, child, third),
                siblingOrder(source, remaining, fourth), siblingOrder(source, third, fourth));
        long id = ready(true);
        var plan = planBody(id, true);
        var choices = (List<Map<String, Object>>) plan.get("members");
        choices.add(Map.of("sourceId", third.getId()));
        choices.add(Map.of("sourceId", fourth.getId()));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = assertExecutableImportPreview(id);
        assertThat(result.path("newPeople").asInt()).isEqualTo(4);
        execute(id, approved(id), 200);

        assertThat(mappings.findByImportIdOrderById(id).stream()
                .filter(mapping -> "ORDER".equals(mapping.getKind()))).hasSize(4);
        for (SiblingOrderAssertion prior : original) {
            SiblingOrderAssertion copied = orders.findById(
                    targetId(id, "ORDER", prior.getId())).orElseThrow();
            assertThat(copied.getParent().getId()).isEqualTo(target.getId());
            assertThat(copied.getOlderMember().getId())
                    .isEqualTo(targetId(id, "MEMBER", prior.getOlderMember().getId()));
            assertThat(copied.getYoungerMember().getId())
                    .isEqualTo(targetId(id, "MEMBER", prior.getYoungerMember().getId()));
            assertThat(copied.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
            assertThat(copied.getSourceNote()).isEqualTo(
                    "Genealogy import " + id + ", order " + prior.getId());
            assertThat(orders.findById(prior.getId()).orElseThrow().getVersion())
                    .isEqualTo(prior.getVersion());
        }
        assertImportDidNotGrantClanAuthority();
    }

    private FamilyRelationship sourceParentEdge() {
        return relationships.findByFamilyTreeIdAndStatus(treeB.getId(), RelationshipStatus.ACCEPTED)
                .stream().filter(edge -> edge.getRelationshipType() == RelationshipType.PARENT_CHILD
                        && edge.getFromMember().getId().equals(source.getId())
                        && edge.getToMember().getId().equals(child.getId()))
                .findFirst().orElseThrow();
    }

    private FamilyRelationship acceptedPartnership(FamilyMember from, FamilyMember to,
            FamilyTree tree, RelationshipType type, PartnershipState state) {
        return relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree)
                .fromMember(from).toMember(to).relationshipType(type)
                .status(RelationshipStatus.ACCEPTED).partnershipState(state)
                .episode("documented-partnership").sourceNote("Original partnership evidence")
                .canonicalKey(type + ":" + from.getId() + ":" + to.getId()
                        + ":documented-partnership").build());
    }

    private SiblingOrderAssertion siblingOrder(FamilyMember parent, FamilyMember older,
            FamilyMember younger) {
        return orders.saveAndFlush(SiblingOrderAssertion.builder().parent(parent)
                .olderMember(older).youngerMember(younger).sourceNote("Documented sibling order")
                .visibility(GenealogyVisibility.MEMBERS_ONLY).build());
    }

    private Map<String, Object> reuseMember(FamilyMember from, FamilyMember to) {
        Map<String, Object> decisions = new HashMap<>();
        fields.forEach(field -> decisions.put(field, Map.of("take", "TARGET")));
        return Map.of("sourceId", from.getId(), "targetId", to.getId(), "fields", decisions,
                "identityEvidenceIds", List.of(proof.getId()), "identityReason", "Shared identity record");
    }

    private void discloseTargets(long id, List<Long> memberIds) throws Exception {
        send(put(base() + "/" + id + "/disclosure"), a,
                Map.of("expectedVersion", version(id), "side", "TARGET", "targetTreeId", treeA.getId(),
                        "fields", fields, "memberIds", memberIds), 200);
    }

    private void savePlanReusingChild(long id) throws Exception {
        discloseTargets(id, List.of(target.getId(), secret.getId()));
        var plan = planBody(id, false);
        ((List<Map<String, Object>>) plan.get("members")).set(1, reuseMember(child, secret));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
    }

    private JsonNode projectedBySource(JsonNode preview, String kind, long sourceId) {
        List<JsonNode> matching = new ArrayList<>();
        preview.path("projection").path(kind).forEach(row -> {
            if (row.path("sourceId").asLong() == sourceId) {
                matching.add(row);
            }
        });
        assertThat(matching).hasSize(1);
        return matching.get(0);
    }

    private JsonNode assertBlockedImportPlan(long id, String... expectedBlockers) throws Exception {
        var before = importProtectedState();
        importAuthorityBeforePlanning = importAuthorityState();
        var beforeAudit = importAuditRows(id);
        JsonNode result = preview(id);
        assertPreviewAudit(id, result, beforeAudit);
        assertThat(result.path("executable").asBoolean()).isFalse();
        List<String> actual = new ArrayList<>();
        result.path("blockers").forEach(code -> actual.add(code.asText()));
        assertThat(actual).containsExactlyInAnyOrder(expectedBlockers);
        assertImportReviewAcl(id, result.path("hash").asText());
        long requestVersion = version(id);
        var beforeRejection = importRequestAndAuditState(id);
        var response = mvc.perform(post(base() + "/" + id + "/execute")
                .header("Authorization", bearer(a)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("expectedVersion", requestVersion,
                        "previewHash", result.path("hash").asText()))))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(409);
        assertThat(json.readTree(response.getContentAsString()).path("errorCode").asText())
                .isEqualTo("IMPORT_PREVIEW_BLOCKED");
        assertThat(version(id)).isEqualTo(requestVersion);
        assertThat(importRequestAndAuditState(id)).isEqualTo(beforeRejection);
        assertThat(read(id, a).path("status").asText()).isEqualTo("REVIEW");
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(importProtectedState()).isEqualTo(before);
        return result;
    }

    private JsonNode assertExecutableImportPreview(long id) throws Exception {
        var before = importProtectedState();
        importAuthorityBeforePlanning = importAuthorityState();
        var beforeAudit = importAuditRows(id);
        JsonNode result = preview(id);
        assertPreviewAudit(id, result, beforeAudit);
        assertThat(result.path("blockers")).isEmpty();
        assertThat(result.path("executable").asBoolean()).isTrue();
        assertImportReviewAcl(id, result.path("hash").asText());
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(importProtectedState()).isEqualTo(before);
        return result;
    }

    private void assertImportReviewAcl(long id, String hash) throws Exception {
        long before = version(id);
        var requestAndAuditBefore = importRequestAndAuditState(id);
        send(post(base() + "/" + id + "/preview"), outsider,
                Map.of("expectedVersion", before), 404);
        send(post(base() + "/" + id + "/execute"), b,
                Map.of("expectedVersion", before, "previewHash", hash), 403);
        assertThat(version(id)).isEqualTo(before);
        assertThat(importRequestAndAuditState(id)).isEqualTo(requestAndAuditBefore);
    }

    private void assertImportDidNotGrantClanAuthority() {
        assertThat(importAuthorityBeforePlanning).isNotNull();
        assertThat(importAuthorityState()).isEqualTo(importAuthorityBeforePlanning);
        assertThat(clans.findById(clanA.getId()).orElseThrow().getOwner().getId()).isEqualTo(a.getId());
        assertThat(clans.findById(clanB.getId()).orElseThrow().getOwner().getId()).isEqualTo(b.getId());
        assertThat(memberships.existsByUserIdAndClanId(b.getId(), clanA.getId())).isFalse();
        assertThat(memberships.existsByUserIdAndClanId(outsider.getId(), clanA.getId())).isFalse();
    }

    private Map<String, List<Map<String, Object>>> importProtectedState() {
        Map<String, List<Map<String, Object>>> state = new HashMap<>(importAuthorityState());
        state.putAll(Map.of(
                "trees", importJdbc.queryForList("select id, version, clan_id, updated_at "
                        + "from family_trees where id in (?, ?) order by id", treeA.getId(), treeB.getId()),
                "members", importJdbc.queryForList("select id, version, full_name, family_tree_id, "
                        + "archived, merged_into_id, imported_to_tree_id, erasure_pending, "
                        + "direct_identifiers_removed from family_members "
                        + "where family_tree_id in (?, ?) order by id", treeA.getId(), treeB.getId()),
                "branches", importJdbc.queryForList("select id, version, tree_id, root_member_id, "
                        + "parent_branch_id, name, status, head_user_id, leadership_version "
                        + "from family_branches where tree_id in (?, ?) order by id", treeA.getId(), treeB.getId()),
                "relationships", importJdbc.queryForList("select id, version, family_tree_id, "
                        + "from_member_id, to_member_id, relationship_type, status, parent_role, "
                        + "parentage_kind, partnership_state, canonical_key, episode, source_note "
                        + "from family_relationships where family_tree_id in (?, ?) order by id",
                        treeA.getId(), treeB.getId()),
                "orders", importJdbc.queryForList("select o.id, o.version, o.parent_id, "
                        + "o.older_member_id, o.younger_member_id, o.source_note, o.visibility "
                        + "from sibling_order_assertions o join family_members m on m.id=o.parent_id "
                        + "where m.family_tree_id in (?, ?) order by o.id", treeA.getId(), treeB.getId()),
                "evidence", importJdbc.queryForList("select e.id, e.version, e.family_member_id, "
                        + "e.private_object_key, e.file_url, e.title from source_evidences e "
                        + "join family_members m on m.id=e.family_member_id "
                        + "where m.family_tree_id in (?, ?) order by e.id", treeA.getId(), treeB.getId())));
        return state;
    }

    private Map<String, List<Map<String, Object>>> importAuthorityState() {
        return Map.of(
                "clans", importJdbc.queryForList("select id, owner_id, ownership_version, updated_at "
                        + "from clans where id in (?, ?) order by id", clanA.getId(), clanB.getId()),
                "memberships", importJdbc.queryForList("select id, user_id, clan_id, role_id, status, "
                        + "joined_at, updated_at from clan_memberships where clan_id in (?, ?) order by id",
                        clanA.getId(), clanB.getId()),
                "roles", importJdbc.queryForList("select id, clan_id, code, name, updated_at "
                        + "from clan_roles where clan_id in (?, ?) order by id", clanA.getId(), clanB.getId()));
    }

    private Map<String, List<Map<String, Object>>> importRequestAndAuditState(long id) {
        return Map.of(
                "request", importJdbc.queryForList("select id, version, source_clan_id, target_clan_id, "
                        + "source_tree_id, source_branch_id, target_tree_id, source_owner_id, target_owner_id, "
                        + "source_owner_epoch, target_owner_epoch, status, source_disclosure_json, "
                        + "target_disclosure_json, plan_json, preview_hash, source_confirmation, "
                        + "target_confirmation, result_json, created_at, updated_at "
                        + "from genealogy_imports where id=?", id),
                "audit", importJdbc.queryForList("select id, actor_id, action, entity_type, entity_id, "
                        + "details, created_at, updated_at from audit_logs "
                        + "where (entity_type='GENEALOGY_IMPORT' and entity_id=?) "
                        + "or actor_id in (?, ?, ?) order by id", id, a.getId(), b.getId(), outsider.getId()));
    }

    private List<Map<String, Object>> importAuditRows(long id) {
        return importJdbc.queryForList("select id, actor_id, action, entity_type, entity_id, details, "
                + "created_at, updated_at from audit_logs "
                + "where entity_type='GENEALOGY_IMPORT' and entity_id=? order by id", id);
    }

    private void assertPreviewAudit(long id, JsonNode preview, List<Map<String, Object>> before)
            throws Exception {
        var after = importAuditRows(id);
        assertThat(after).hasSize(before.size() + 1);
        assertThat(after.subList(0, before.size())).isEqualTo(before);
        var appended = after.get(after.size() - 1);
        assertThat(appended.get("actor_id")).isEqualTo(a.getId());
        assertThat(appended.get("action")).isEqualTo("GENEALOGY_IMPORT_PREVIEW");
        assertThat(appended.get("entity_id")).isEqualTo(id);
        assertThat(json.readTree(appended.get("details").toString()))
                .isEqualTo(json.readTree(json.writeValueAsString(Map.of(
                        "version", preview.path("version").asLong(),
                        "sourceClanId", clanB.getId(), "targetClanId", clanA.getId()))));
    }

    @ParameterizedTest
    @ValueSource(strings = {"SOURCE", "TARGET"})
    void reusedIdentityReconcilesOnlyTheExplicitlyChosenAliasSet(String take) throws Exception {
        MemberName original = importAlias(source, "Shared alias", "ALIAS", "Source citation",
                GenealogyVisibility.RESTRICTED);
        MemberName added = importAlias(source, "Additional alias", "ALIAS", "Additional source citation",
                GenealogyVisibility.RESTRICTED);
        MemberName retained = importAlias(target, "Shared alias", "ALIAS", "Target citation",
                GenealogyVisibility.MEMBERS_ONLY);
        MemberName differentType = importAlias(target, "Shared alias", "FORMER", "Former-name citation",
                GenealogyVisibility.MEMBERS_ONLY);
        MemberName differentValue = importAlias(target, "Obsolete alias", "ALIAS", "Old citation",
                GenealogyVisibility.MEMBERS_ONLY);
        long id = ready(false);
        List<String> sharedFields = new ArrayList<>(fields);
        sharedFields.add("names");
        send(put(base() + "/" + id + "/disclosure"), b,
                Map.of("expectedVersion", version(id), "side", "SOURCE", "fields", sharedFields,
                        "evidenceIds", List.of(proof.getId())), 200);
        send(put(base() + "/" + id + "/disclosure"), a,
                Map.of("expectedVersion", version(id), "side", "TARGET", "targetTreeId", treeA.getId(),
                        "fields", sharedFields, "memberIds", List.of(target.getId())), 200);
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        var decisions = (Map<String, Object>) choices.get(0).get("fields");
        decisions.put("names", Map.of("take", take, "evidenceIds", List.of(proof.getId())));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        execute(id, approved(id), 200);

        assertThat(targetId(id, "MEMBER", source.getId())).isEqualTo(target.getId());
        assertThat(targetId(id, "NAME", original.getId())).isEqualTo(retained.getId());
        List<MemberName> actual = aliasNames.findByMemberId(target.getId());
        if ("SOURCE".equals(take)) {
            assertThat(actual).extracting(MemberName::getValue)
                    .containsExactlyInAnyOrder("Shared alias", "Additional alias");
            MemberName updated = aliasNames.findById(retained.getId()).orElseThrow();
            assertThat(updated.getNameType()).isEqualTo("ALIAS");
            assertThat(updated.getSourceNote()).isEqualTo("Source citation");
            assertThat(updated.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
            assertThat(aliasNames.findById(differentType.getId())).isEmpty();
            assertThat(aliasNames.findById(differentValue.getId())).isEmpty();
            long copiedId = targetId(id, "NAME", added.getId());
            assertThat(copiedId).isNotEqualTo(added.getId());
            assertThat(aliasNames.findById(copiedId).orElseThrow().getMember().getId())
                    .isEqualTo(target.getId());
        } else {
            assertThat(actual).extracting(MemberName::getId)
                    .containsExactlyInAnyOrder(retained.getId(), differentType.getId(), differentValue.getId());
            MemberName unchanged = aliasNames.findById(retained.getId()).orElseThrow();
            assertThat(unchanged.getSourceNote()).isEqualTo("Target citation");
            assertThat(unchanged.getVisibility()).isEqualTo(GenealogyVisibility.MEMBERS_ONLY);
            assertThat(mappings.findByImportIdOrderById(id))
                    .noneMatch(mapping -> "NAME".equals(mapping.getKind())
                            && added.getId().equals(mapping.getSourceId()));
        }
        assertThat(aliasNames.findByMemberId(source.getId())).extracting(MemberName::getId)
                .containsExactlyInAnyOrder(original.getId(), added.getId());
        assertThat(aliasNames.findById(original.getId()).orElseThrow().getSourceNote())
                .isEqualTo("Source citation");
    }

    private MemberName importAlias(FamilyMember member, String value, String type, String note,
            GenealogyVisibility visibility) {
        return aliasNames.saveAndFlush(MemberName.builder()
                .member(member).value(value).normalizedValue(value.toLowerCase(Locale.ROOT))
                .nameType(type).sourceNote(note).visibility(visibility).build());
    }

    @Test
    void disclosedTargetEvidenceCanProveIdentityWithoutCopyingItsPrivateFile()
            throws Exception {
        SourceEvidence targetProof = targetEvidence(secret);
        long id = readyWithTargetEvidence(targetProof);
        long evidenceBefore = evidence.count();

        JsonNode result = preview(id);

        assertThat(result.path("executable").asBoolean()).withFailMessage(result.toString()).isTrue();
        JsonNode metadata = targetEvidenceMetadata(result, targetProof.getId());
        assertThat(metadata.path("title").asText()).isEqualTo(targetProof.getTitle());
        assertThat(metadata.path("memberId").asLong()).isEqualTo(secret.getId());
        assertThat(metadata.path("privateFileKeptAtSource").asBoolean()).isTrue();
        assertThat(result.toString())
                .doesNotContain(targetProof.getPrivateObjectKey(), targetProof.getFileUrl());

        execute(id, approved(id), 200);

        assertThat(targetId(id, "MEMBER", source.getId())).isEqualTo(target.getId());
        assertThat(mappings.findByImportIdOrderById(id))
                .noneMatch(mapping -> "EVIDENCE".equals(mapping.getKind())
                        && targetProof.getId().equals(mapping.getSourceId()));
        assertThat(evidence.count()).isEqualTo(evidenceBefore + 1);
        SourceEvidence retained = evidence.findById(targetProof.getId()).orElseThrow();
        assertThat(retained.getFamilyMember().getId()).isEqualTo(secret.getId());
        assertThat(retained.getPrivateObjectKey()).isEqualTo(targetProof.getPrivateObjectKey());
        assertThat(retained.getFileUrl()).isEqualTo(targetProof.getFileUrl());
        assertThat(retained.getVersion()).isEqualTo(targetProof.getVersion());
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "privacy-hold", "identifiers-removed", "deleted-evidence"})
    void targetEvidenceIsRecheckedAfterDisclosureBeforeItCanProveIdentity(String change)
            throws Exception {
        SourceEvidence targetProof = targetEvidence(secret);
        long id = readyWithTargetEvidence(targetProof);
        JsonNode before = preview(id);
        assertThat(before.path("executable").asBoolean()).withFailMessage(before.toString()).isTrue();
        assertThat(targetEvidenceMetadata(before, targetProof.getId()).isMissingNode()).isFalse();
        if ("deleted-evidence".equals(change)) {
            evidence.deleteById(targetProof.getId());
            evidence.flush();
        } else {
            switch (change) {
                case "archived" -> secret.setArchived(true);
                case "privacy-hold" -> secret.setErasurePending(true);
                case "identifiers-removed" -> secret.setDirectIdentifiersRemoved(true);
                default -> throw new IllegalArgumentException(change);
            }
            secret = members.saveAndFlush(secret);
        }

        JsonNode after = preview(id);

        assertThat(after.path("executable").asBoolean()).isFalse();
        assertThat(targetEvidenceMetadata(after, targetProof.getId()).isMissingNode()).isTrue();
        assertThat(after.toString()).doesNotContain(targetProof.getTitle(), targetProof.getDescription());
        importBlockedWithoutDestinationWrites(id, "IDENTITY_CONNECTION_UNCONFIRMED");
        assertThat(members.findById(source.getId()).orElseThrow().getImportedToTreeId()).isNull();
        assertThat(members.findById(child.getId()).orElseThrow().getImportedToTreeId()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"undisclosed-member", "foreign-tree", "missing-evidence"})
    void targetDisclosureRejectsEvidenceOutsideItsExplicitMemberGrant(String invalid)
            throws Exception {
        long id = ready(false);
        SourceEvidence invalidProof = targetEvidence("foreign-tree".equals(invalid) ? remaining : secret);
        long beforeVersion = version(id);
        JsonNode before = read(id, a).deepCopy();
        long evidenceId = "missing-evidence".equals(invalid) ? Long.MAX_VALUE : invalidProof.getId();

        var response = mvc.perform(put(base() + "/" + id + "/disclosure")
                .header("Authorization", bearer(a))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("expectedVersion", beforeVersion, "side", "TARGET",
                        "targetTreeId", treeA.getId(), "fields", fields,
                        "memberIds", List.of(target.getId()), "evidenceIds", List.of(evidenceId)))))
                .andReturn().getResponse();

        assertThat(response.getStatus()).isEqualTo(400);
        assertThat(json.readTree(response.getContentAsString()).path("message").asText())
                .isEqualTo("Invalid genealogy import payload");
        assertThat(response.getContentAsString())
                .doesNotContain(invalidProof.getTitle(), invalidProof.getPrivateObjectKey());
        JsonNode after = read(id, a);
        assertThat(after.path("version").asLong()).isEqualTo(beforeVersion);
        assertThat(after.path("manifest").path("targetDisclosure"))
                .isEqualTo(before.path("manifest").path("targetDisclosure"));
        JsonNode unchanged = preview(id);
        assertThat(unchanged.path("executable").asBoolean())
                .withFailMessage(unchanged.toString()).isTrue();
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    private SourceEvidence targetEvidence(FamilyMember member) {
        return evidence.saveAndFlush(
                SourceEvidence.builder()
                        .familyMember(member)
                        .title("Target citation " + UUID.randomUUID())
                        .description("Private target citation " + UUID.randomUUID())
                        .sourceType("DOCUMENT")
                        .privateObjectKey("target-private-" + UUID.randomUUID() + ".pdf")
                        .fileUrl("https://private.example.test/" + UUID.randomUUID() + ".pdf")
                        .fileContentType("application/pdf")
                        .fileSize(12L)
                        .build());
    }

    private long readyWithTargetEvidence(SourceEvidence targetProof) throws Exception {
        long id = ready(false);
        send(put(base() + "/" + id + "/disclosure"), a,
                Map.of("expectedVersion", version(id), "side", "TARGET",
                        "targetTreeId", treeA.getId(), "fields", fields,
                        "memberIds", List.of(target.getId(), secret.getId()),
                        "evidenceIds", List.of(targetProof.getId())), 200);
        var plan = planBody(id, false);
        plan.put("connection", Map.of("type", "SAME_PERSON", "sourceId", source.getId(),
                "targetId", target.getId(), "evidenceIds", List.of(targetProof.getId())));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        return id;
    }

    private JsonNode targetEvidenceMetadata(JsonNode preview, Long evidenceId) {
        for (JsonNode metadata : preview.path("comparison").path("evidence")) {
            if (metadata.path("id").asLong() == evidenceId) {
                return metadata;
            }
        }
        return MissingNode.getInstance();
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "merged", "identifiers-removed", "imported-history"})
    void unavailableSourceCannotBeImportedEvenAfterDisclosure(String state) throws Exception {
        long id = ready(false);
        switch (state) {
            case "archived" -> child.setArchived(true);
            case "merged" -> child.setMergedInto(remaining);
            case "identifiers-removed" -> child.setDirectIdentifiersRemoved(true);
            case "imported-history" -> child.setImportedToTreeId(treeA.getId());
            default -> throw new IllegalArgumentException(state);
        }
        members.saveAndFlush(child);
        importBlockedWithoutDestinationWrites(id, "SOURCE_MEMBER_UNAVAILABLE:" + child.getId());
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "merged", "privacy-hold", "identifiers-removed", "imported-history"})
    void disclosedDestinationCannotReuseAnUnavailableIdentity(String state) throws Exception {
        long id = ready(false);
        switch (state) {
            case "archived" -> target.setArchived(true);
            case "merged" -> target.setMergedInto(secret);
            case "privacy-hold" -> target.setErasurePending(true);
            case "identifiers-removed" -> target.setDirectIdentifiersRemoved(true);
            case "imported-history" -> target.setImportedToTreeId(treeB.getId());
            default -> throw new IllegalArgumentException(state);
        }
        members.saveAndFlush(target);
        importBlockedWithoutDestinationWrites(id, "TARGET_MEMBER_UNAVAILABLE");
    }

    @ParameterizedTest
    @EnumSource(value = RelationshipStatus.class, names = {"PROPOSED", "DISPUTED"})
    void unresolvedSourceRelationshipBlocksTheWholeImport(RelationshipStatus status) throws Exception {
        long id = ready(false);
        var edge = relationships.findAll().stream()
                .filter(e -> e.getFromMember().getId().equals(source.getId())).findFirst().orElseThrow();
        edge.setStatus(status);
        relationships.saveAndFlush(edge);
        importBlockedWithoutDestinationWrites(id, "UNRESOLVED_SOURCE_RELATIONSHIPS");
    }

    @ParameterizedTest
    @ValueSource(strings = {"connection", "branch", "visibility", "invalid-visibility", "dependencies", "copy-dependency"})
    void incompletePlanCannotBecomeExecutable(String missing) throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        String blocker;
        if (missing.equals("invalid-visibility")) {
            plan.put("visibility", "PUBLIC");
            blocker = "INVALID_TARGET_VISIBILITY";
        } else if (missing.equals("copy-dependency")) {
            var decisions = new HashMap<>((Map<String, String>) plan.get("dependencies"));
            decisions.put("events", "COPY_TO_TARGET");
            plan.put("dependencies", decisions);
            blocker = "DEPENDENCY_DECISIONS_REQUIRED";
        } else {
            plan.put(missing, null);
            blocker = missing.equals("dependencies") ? "DEPENDENCY_DECISIONS_REQUIRED" : "IMPORT_PLAN_REQUIRED";
        }
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        importBlockedWithoutDestinationWrites(id, blocker);
    }

    @ParameterizedTest
    @ValueSource(strings = {"unknown-type", "missing-type", "outside-source", "outside-target", "unproven-identity",
            "invalid-parent-role", "unresolved-without-note", "unresolved-blank-note"})
    void connectionMustReferToDisclosedPeopleAndHaveItsRequiredProof(String invalid) throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        var connection = new HashMap<>((Map<String, Object>) plan.get("connection"));
        String blocker;
        switch (invalid) {
            case "unknown-type", "missing-type" -> {
                connection.put("type", invalid.equals("missing-type") ? null : "SPOUSE");
                blocker = "INVALID_CONNECTION";
            }
            case "outside-source" -> {
                connection.put("sourceId", remaining.getId());
                blocker = "CONNECTION_OUTSIDE_DISCLOSURE";
            }
            case "outside-target" -> {
                connection.put("targetId", secret.getId());
                blocker = "CONNECTION_OUTSIDE_DISCLOSURE";
            }
            case "unproven-identity" -> {
                connection.put("evidenceIds", List.of());
                blocker = "IDENTITY_CONNECTION_UNCONFIRMED";
            }
            case "invalid-parent-role" -> {
                connection.put("type", "PARENT_CHILD");
                connection.put("kind", "BIOLOGICAL");
                connection.put("role", "UNKNOWN_ROLE");
                blocker = "INVALID_PARENT_CONNECTION";
            }
            case "unresolved-without-note", "unresolved-blank-note" -> {
                connection.put("type", "UNRESOLVED");
                if (invalid.equals("unresolved-blank-note")) {
                    connection.put("note", " ");
                }
                blocker = "UNRESOLVED_ORIGIN_NOTE_REQUIRED";
            }
            default -> throw new IllegalArgumentException(invalid);
        }
        plan.put("connection", connection);
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        importBlockedWithoutDestinationWrites(id, blocker);
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "unanchored", "different-root", "missing"})
    void existingBranchMustBeActiveAndAnchoredAtTheExactProjectedRoot(String invalid) throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        if (invalid.equals("missing")) {
            plan.put("branch", Map.of("rootSourceMemberId", source.getId(), "existingBranchId", Long.MAX_VALUE));
        } else {
            switch (invalid) {
                case "archived" -> targetBranch.setStatus(BranchStatus.ARCHIVED);
                case "unanchored" -> targetBranch.setRootMember(null);
                case "different-root" -> targetBranch.setRootMember(secret);
                default -> throw new IllegalArgumentException(invalid);
            }
            branches.saveAndFlush(targetBranch);
        }
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        importBlockedWithoutDestinationWrites(id, "INVALID_EXISTING_BRANCH");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "blank", "overlong"})
    void aNewBranchRequiresABoundedName(String invalid) throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        var placement = new HashMap<String, Object>();
        placement.put("rootSourceMemberId", child.getId());
        if (!invalid.equals("missing")) {
            placement.put("name", invalid.equals("blank") ? " " : "x".repeat(256));
        }
        plan.put("branch", placement);
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        importBlockedWithoutDestinationWrites(id, "BRANCH_NAME_REQUIRED");
    }

    private void importBlockedWithoutDestinationWrites(long id, String blocker) throws Exception {
        long count = members.countByFamilyTreeClanId(clanA.getId());
        long branchCount = branches.count();
        String originalName = members.findById(target.getId()).orElseThrow().getFullName();
        JsonNode result = preview(id);
        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString()).contains(blocker);
        execute(id, result.path("hash").asText(), 409);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(count);
        assertThat(branches.count()).isEqualTo(branchCount);
        assertThat(members.findById(target.getId()).orElseThrow().getFullName()).isEqualTo(originalName);
    }

    @Test
    void invitationPreviewCannotAuthorizeImportBeforeAcceptanceAndTargetDisclosure()
            throws Exception {
        long before = members.countByFamilyTreeClanId(clanA.getId());
        long id = open(false);

        JsonNode result = preview(id);

        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString())
                .contains("INVITATION_NOT_ACCEPTED", "TARGET_DISCLOSURE_REQUIRED", "IMPORT_PLAN_REQUIRED");
        assertThat(result.path("newPeople").asInt()).isZero();
        assertThat(result.path("reusedPeople").asInt()).isZero();
        send(
                post(base() + "/" + id + "/confirm"),
                a,
                Map.of(
                        "expectedVersion", version(id),
                        "side", "TARGET",
                        "previewHash", result.path("hash").asText()),
                409);
        execute(id, result.path("hash").asText(), 409);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
        assertThat(read(id, a).path("status").asText()).isEqualTo("INVITED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-source-id", "duplicate-source-id", "outside-source-scope"})
    void memberDecisionsMustIdentifyEachDisclosedSourceExactlyOnce(String invalidDecision)
            throws Exception {
        long id = ready(false);
        long before = members.countByFamilyTreeClanId(clanA.getId());
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        switch (invalidDecision) {
            case "missing-source-id" -> choices.add(Map.of("fields", Map.of()));
            case "duplicate-source-id" -> choices.add(choices.get(0));
            case "outside-source-scope" -> choices.add(Map.of("sourceId", remaining.getId()));
            default -> throw new IllegalArgumentException(invalidDecision);
        }
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);

        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString()).contains("INVALID_MEMBER_DECISION");
        execute(id, result.path("hash").asText(), 409);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
        assertThat(members.findById(remaining.getId()).orElseThrow().getImportedToTreeId()).isNull();
    }

    @Test
    void reusingIdentityStillRequiresAnExplicitDecisionForEveryDisclosedField()
            throws Exception {
        long id = ready(false);
        long before = members.countByFamilyTreeClanId(clanA.getId());
        LocalDate originalBirth = target.getDateOfBirth();
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        var decisions = (Map<String, Object>) choices.get(0).get("fields");
        decisions.remove("birthDate");
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);

        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString())
                .contains("FIELD_DECISION_REQUIRED:" + source.getId() + ":birthDate");
        assertThat(members.findById(target.getId()).orElseThrow().getDateOfBirth())
                .isEqualTo(originalBirth);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
    }

    @Test
    void evidenceDoesNotAuthorizeCopyingAnUndisclosedProfileField() throws Exception {
        String privateBiography = "Undisclosed source biography " + UUID.randomUUID();
        source.setBiography(privateBiography);
        source = members.saveAndFlush(source);
        long id = ready(false);
        long before = members.countByFamilyTreeClanId(clanA.getId());
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        var decisions = (Map<String, Object>) choices.get(0).get("fields");
        decisions.put(
                "biography", Map.of("take", "SOURCE", "evidenceIds", List.of(proof.getId())));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);

        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString()).contains("UNDISCLOSED_FIELD_DECISION");
        assertThat(result.toString()).doesNotContain(privateBiography);
        assertThat(members.findById(target.getId()).orElseThrow().getBiography()).isNull();
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
    }

    @Test
    void combiningProvenFieldsCannotCreateDeathBeforeBirth() throws Exception {
        source.setDateOfBirth(LocalDate.of(1980, 1, 1));
        source = members.saveAndFlush(source);
        target.setDateOfDeath(LocalDate.of(1975, 1, 1));
        target.setLifeStatus(LifeStatus.DECEASED);
        target = members.saveAndFlush(target);
        long id = ready(false);
        long before = members.countByFamilyTreeClanId(clanA.getId());
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        var decisions = (Map<String, Object>) choices.get(0).get("fields");
        decisions.put(
                "birthDate", Map.of("take", "SOURCE", "evidenceIds", List.of(proof.getId())));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);

        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString())
                .contains("MEMBER_PROFILE_CONFLICT:" + source.getId())
                .doesNotContain("FIELD_EVIDENCE_REQUIRED");
        execute(id, result.path("hash").asText(), 409);
        FamilyMember unchanged = members.findById(target.getId()).orElseThrow();
        assertThat(unchanged.getDateOfBirth()).isEqualTo(LocalDate.of(1970, 1, 1));
        assertThat(unchanged.getDateOfDeath()).isEqualTo(LocalDate.of(1975, 1, 1));
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
    }

    @Test
    void restrictedNewProfilesDoNotPermitOverwritingAPublishedGuestTreeProfile()
            throws Exception {
        source.setFullName("Source correction " + UUID.randomUUID());
        source = members.saveAndFlush(source);
        String originalName = target.getFullName();
        long id = ready(false);
        long before = members.countByFamilyTreeClanId(clanA.getId());
        websites.saveAndFlush(
                ClanWebsite.builder()
                        .clan(clanA)
                        .slug("guest-import-" + UUID.randomUUID())
                        .isPublished(true)
                        .selectionJson(
                                json.writeValueAsString(
                                        Map.of("guestTreeIds", List.of(treeA.getId()))))
                        .build());
        var keepTarget = planBody(id, false);
        keepTarget.put("visibility", "RESTRICTED");
        send(put(base() + "/" + id + "/plan"), a, keepTarget, 200);
        JsonNode safePreview = preview(id);
        assertThat(safePreview.path("executable").asBoolean())
                .withFailMessage(safePreview.toString()).isTrue();

        var changeTarget = planBody(id, false);
        changeTarget.put("visibility", "RESTRICTED");
        var choices = (List<Map<String, Object>>) changeTarget.get("members");
        var decisions = (Map<String, Object>) choices.get(0).get("fields");
        decisions.put(
                "fullName", Map.of("take", "SOURCE", "evidenceIds", List.of(proof.getId())));
        send(put(base() + "/" + id + "/plan"), a, changeTarget, 200);

        JsonNode unsafePreview = preview(id);

        assertThat(unsafePreview.path("executable").asBoolean()).isFalse();
        assertThat(unsafePreview.path("blockers").toString())
                .contains("TARGET_WEBSITE_DISCLOSURE_REQUIRES_RESOLUTION")
                .doesNotContain("FIELD_EVIDENCE_REQUIRED");
        assertThat(members.findById(target.getId()).orElseThrow().getFullName())
                .isEqualTo(originalName);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
    }

    @Test
    void reusingAnExistingBranchCannotMoveItUnderADifferentParent() throws Exception {
        FamilyBranch requestedParent = branch(treeA, secret, null);
        String originalName = targetBranch.getName();
        long id = ready(false);
        long before = members.countByFamilyTreeClanId(clanA.getId());
        var plan = planBody(id, false);
        plan.put(
                "branch",
                Map.of(
                        "rootSourceMemberId", source.getId(),
                        "existingBranchId", targetBranch.getId(),
                        "parentBranchId", requestedParent.getId()));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);

        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString())
                .contains("EXISTING_BRANCH_PLACEMENT_UNCHANGED");
        execute(id, result.path("hash").asText(), 409);
        FamilyBranch unchanged = branches.findById(targetBranch.getId()).orElseThrow();
        assertThat(unchanged.getParentBranch()).isNull();
        assertThat(unchanged.getName()).isEqualTo(originalName);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
    }

    @Test
    void missingSourceMemberDecisionBlocksPreviewWithoutWritingProfiles() throws Exception {
        long id = ready(false);
        long before = members.countByFamilyTreeClanId(clanA.getId());
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        choices.removeIf(choice -> child.getId().equals(choice.get("sourceId")));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);
        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString())
                .contains("MEMBER_DECISION_REQUIRED:" + child.getId());
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
    }

    @Test
    void sameTargetCannotBeReusedForTwoSourcePeople() throws Exception {
        long id = ready(false);
        long before = members.countByFamilyTreeClanId(clanA.getId());
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        Map<String, Object> keep = new HashMap<>();
        fields.forEach(field -> keep.put(field, Map.of("take", "TARGET")));
        choices.set(1, Map.of("sourceId", child.getId(), "targetId", target.getId(), "fields", keep));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);
        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString()).contains("TARGET_MEMBER_UNAVAILABLE");
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
    }

    @Test
    void targetMustDiscloseEverySourceFieldBeforeReusingAnIdentity() throws Exception {
        long id = ready(false);
        send(put(base() + "/" + id + "/disclosure"), a,
                Map.of("expectedVersion", version(id), "side", "TARGET",
                        "targetTreeId", treeA.getId(), "fields", List.of("fullName"),
                        "memberIds", List.of(target.getId()), "evidenceIds", List.of()), 200);
        send(put(base() + "/" + id + "/plan"), a, planBody(id, false), 200);

        JsonNode result = preview(id);
        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString()).contains("TARGET_FIELDS_NOT_DISCLOSED");
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    @Test
    void changedSourceFieldNeedsItsOwnEvidenceEvenWhenIdentityIsProven() throws Exception {
        target.setFullName("Destination name " + UUID.randomUUID());
        target = members.saveAndFlush(target);
        String original = target.getFullName();
        long id = ready(false);
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        Map<String, Object> decisions = new HashMap<>();
        fields.forEach(field -> decisions.put(field, Map.of("take", "TARGET")));
        decisions.put("fullName", Map.of("take", "SOURCE"));
        choices.set(0, Map.of("sourceId", source.getId(), "targetId", target.getId(),
                "fields", decisions));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);
        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString())
                .contains("FIELD_EVIDENCE_REQUIRED:" + source.getId() + ":fullName");
        assertThat(members.findById(target.getId()).orElseThrow().getFullName()).isEqualTo(original);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    @Test
    void allDependencyDecisionsMustExplicitlyKeepSource() throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        var dependencies = (Map<String, String>) plan.get("dependencies");
        dependencies.remove("finance");
        send(put(base() + "/" + id + "/plan"), a, plan, 200);

        JsonNode result = preview(id);
        assertThat(result.path("executable").asBoolean()).isFalse();
        assertThat(result.path("blockers").toString()).contains("DEPENDENCY_DECISIONS_REQUIRED");
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    @Test
    void reusedPersonDoesNotConsumeQuotaAndExactRemainingSlotIsEnough() throws Exception {
        long before = members.countByFamilyTreeClanId(clanA.getId());
        var policy = settings.findById(1L).orElseThrow();
        int previous = policy.getFreeMaxMembers();
        try {
            policy.setFreeMaxMembers(Math.toIntExact(before + 1));
            settings.saveAndFlush(policy);
            long id = ready(false);
            JsonNode result = preview(id);
            assertThat(result.path("executable").asBoolean()).withFailMessage(result.toString()).isTrue();
            assertThat(result.path("newPeople").intValue()).isEqualTo(1);
            assertThat(result.path("reusedPeople").intValue()).isEqualTo(1);
            assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before);
            execute(id, approved(id), 200);
            assertThat(members.countByFamilyTreeClanId(clanA.getId())).isEqualTo(before + 1);
            assertThat(targetId(id, "MEMBER", source.getId())).isEqualTo(target.getId());
        } finally {
            var restored = settings.findById(1L).orElseThrow();
            restored.setFreeMaxMembers(previous);
            settings.saveAndFlush(restored);
        }
    }

    @ParameterizedTest
    @EnumSource(EventStatus.class)
    void sourceEventsRemainUsableAfterImportWithoutChangingTheirStatus(EventStatus status) throws Exception {
        var viewer = newUser();
        membership(viewer, clanB, MembershipStatus.ACTIVE);
        var event = events.saveAndFlush(
                Event.builder()
                        .clan(clanB)
                        .relatedMember(child)
                        .name("Source event retained after import")
                        .financePlanRequired(false)
                        .status(status)
                        .startTime(BusinessTime.nowVietnam().plusDays(1).withNano(0))
                        .build());
        long id = ready(false);
        var preview = preview(id);
        assertThat(preview.path("executable").asBoolean()).withFailMessage(preview.toString()).isTrue();
        assertThat(preview.at("/dependencies/Event").asInt()).isEqualTo(1);
        assertThat(preview.toString()).doesNotContain(event.getName());
        execute(id, approved(id), 200);
        var retained = events.findById(event.getId()).orElseThrow();
        assertThat(retained.getClan().getId()).isEqualTo(clanB.getId());
        assertThat(retained.getRelatedMember().getId()).isEqualTo(child.getId());
        assertThat(retained.getStatus()).isEqualTo(status);
        assertThat(retained.getVersion()).isEqualTo(event.getVersion());
        assertThat(retained.getEndTime()).isNull();
        assertThat(members.findById(child.getId()).orElseThrow().isArchived()).isTrue();
        String eventUrl = "/api/v1/clans/" + clanB.getId() + "/events/" + event.getId();
        send(get(eventUrl), b, null, 200);
        send(get(eventUrl), viewer, null, status == EventStatus.DRAFT ? 404 : 200);
        send(get("/api/v1/clans/" + clanA.getId() + "/events/" + event.getId()), a, null, 404);
        if (status != EventStatus.CANCELLED) {
            send(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch(eventUrl), b,
                    Map.of("expectedVersion", retained.getVersion(), "name", "Updated source event"), 200);
        }
        send(post("/api/v1/clans/" + clanB.getId() + "/events"), b,
                Map.of("name", "New attachment is not allowed", "relatedMemberId", child.getId()), 400);
    }

    @ParameterizedTest
    @EnumSource(
            value = ParentageKind.class,
            names = {"ADOPTIVE", "LEGAL"})
    void parentConnectionKeepsNonBiologicalKindAndAnEpisode(ParentageKind kind) throws Exception {
        target.setDateOfBirth(LocalDate.of(1940, 1, 1));
        target = members.saveAndFlush(target);
        long id = ready(false);
        var plan = newRootPlan(id, "PARENT_CHILD");
        var connection = new HashMap<>((Map<String, Object>) plan.get("connection"));
        connection.put("kind", kind.name());
        plan.put("connection", connection);
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        JsonNode preview = preview(id);
        assertThat(preview.path("projection").path("relationships").toString())
                .contains(kind.name(), "genealogy-import-");
        execute(id, approved(id), 200);
        long importedRoot = targetId(id, "MEMBER", source.getId());
        assertThat(
                        relationships.findByFamilyTreeIdAndStatus(
                                treeA.getId(), RelationshipStatus.ACCEPTED))
                .anySatisfy(
                        edge -> {
                            assertThat(edge.getFromMember().getId()).isEqualTo(target.getId());
                            assertThat(edge.getToMember().getId()).isEqualTo(importedRoot);
                            assertThat(edge.getParentageKind()).isEqualTo(kind);
                            assertThat(edge.getEpisode()).isEqualTo("genealogy-import-" + id);
                        });
    }

    @Test
    void sourceGrantDoesNotAutomaticallyDiscloseNewDescendants() throws Exception {
        long id = ready(false);
        var added = newMember(treeB, "Not granted " + UUID.randomUUID());
        acceptedParent(child, added, treeB);
        send(get(base() + "/" + id), a, null, 409);
        JsonNode inbox = send(get(base() + "?clanId=" + clanB.getId()), b, null, 200);
        long currentVersion = inbox.path("content").get(0).path("version").asLong();
        send(
                put(base() + "/" + id + "/disclosure"),
                b,
                Map.of(
                        "expectedVersion",
                        currentVersion,
                        "side",
                        "SOURCE",
                        "fields",
                        fields,
                        "evidenceIds",
                        List.of(proof.getId())),
                200);
        assertThat(read(id, a).path("manifest").path("sourcePeople").size()).isEqualTo(3);
    }

    @Test
    void onlyTargetOwnerCanEditPlanAndListDoesNotRevealComparisonProfiles() throws Exception {
        long id = ready(false);
        send(put(base() + "/" + id + "/plan"), b, planBody(id, false), 403);
        JsonNode list = send(get(base() + "?clanId=" + clanB.getId()), b, null, 200);
        assertThat(list.toString())
                .doesNotContain(source.getFullName(), target.getFullName(), "Ancestral record");
    }

    @Test
    void changedSourceDisclosureWithdrawsTargetGrantAndPlan() throws Exception {
        long id = ready(false);
        approved(id);
        send(
                put(base() + "/" + id + "/disclosure"),
                b,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "SOURCE",
                        "fields",
                        List.of("fullName"),
                        "evidenceIds",
                        List.of(proof.getId())),
                200);
        JsonNode revised = read(id, b);
        assertThat(revised.path("targetTreeId").isNull()).isTrue();
        assertThat(revised.path("plan").size()).isZero();
        assertThat(revised.path("manifest").path("targetPeople").size()).isZero();
        assertThat(revised.path("sourceConfirmed").asBoolean()).isFalse();
        assertThat(revised.path("targetConfirmed").asBoolean()).isFalse();
    }

    @Test
    void metadataChildrenOfDiscoveredDescendantBranchAreIncludedWithoutUiPaging() throws Exception {
        var grandchild = newMember(treeB, "Grandchild " + UUID.randomUUID());
        acceptedParent(child, grandchild, treeB);
        var discovered = branch(treeB, grandchild, null);
        var unknown = branch(treeB, null, discovered);
        branch(treeB, remaining, unknown);
        long id = open(false);
        JsonNode manifest = read(id, a).path("manifest");
        assertThat(manifest.path("sourcePeople").size()).isEqualTo(4);
        assertThat(manifest.path("sourceBranchIds").size()).isEqualTo(5);
    }

    @Test
    void pendingDestinationEditBlocksImportWithoutSharingItsPayload() throws Exception {
        long id = ready(false);
        proposals.saveAndFlush(
                ChangeProposal.builder()
                        .familyTree(treeA)
                        .subjectMember(target)
                        .proposer(a)
                        .title("Pending edit")
                        .action(ProposalAction.PATCH_MEMBER)
                        .status(ChangeProposalStatus.PENDING)
                        .payloadJson("{\"privateTargetPending\":\"sensitive\"}")
                        .build());
        JsonNode p = preview(id);
        assertThat(p.path("executable").asBoolean()).isFalse();
        assertThat(p.path("blockers").toString()).contains("OPEN_CHANGE_PROPOSALS");
        assertThat(p.toString()).doesNotContain("privateTargetPending", "sensitive");
    }

    @Test
    void existingDestinationSiblingOrderParticipatesInCycleValidation() throws Exception {
        acceptedParent(source, remaining, treeB);
        var t1 = newMember(treeA, child.getFullName());
        var t2 = newMember(treeA, remaining.getFullName());
        acceptedParent(target, t1, treeA);
        acceptedParent(target, t2, treeA);
        orders.saveAndFlush(
                SiblingOrderAssertion.builder()
                        .parent(source)
                        .olderMember(child)
                        .youngerMember(remaining)
                        .sourceNote("Source birth order")
                        .build());
        orders.saveAndFlush(
                SiblingOrderAssertion.builder()
                        .parent(target)
                        .olderMember(t2)
                        .youngerMember(t1)
                        .sourceNote("Destination birth order")
                        .build());
        long id = open(false);
        send(post(base() + "/" + id + "/accept"), a, Map.of("expectedVersion", version(id)), 200);
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        fields,
                        "memberIds",
                        List.of(target.getId(), t1.getId(), t2.getId())),
                200);
        var plan = planBody(id, false);
        Map<String, Object> decisions = new HashMap<>();
        fields.forEach(f -> decisions.put(f, Map.of("take", "TARGET")));
        plan.put(
                "members",
                List.of(
                        Map.of(
                                "sourceId",
                                source.getId(),
                                "targetId",
                                target.getId(),
                                "fields",
                                decisions),
                        Map.of(
                                "sourceId",
                                child.getId(),
                                "targetId",
                                t1.getId(),
                                "fields",
                                decisions,
                                "identityEvidenceIds",
                                List.of(proof.getId()),
                                "identityReason",
                                "Verified by original record"),
                        Map.of(
                                "sourceId",
                                remaining.getId(),
                                "targetId",
                                t2.getId(),
                                "fields",
                                decisions,
                                "identityEvidenceIds",
                                List.of(proof.getId()),
                                "identityReason",
                                "Verified by original record")));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString()).contains("SIBLING_ORDER_CYCLE");
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    private void acceptedParent(FamilyMember parent, FamilyMember descendant, FamilyTree tree) {
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(parent)
                        .toMember(descendant)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(ParentRole.FATHER)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("Verified parent record")
                        .canonicalKey(
                                "PARENT_CHILD:"
                                        + parent.getId()
                                        + ":"
                                        + descendant.getId()
                                        + ":BIOLOGICAL")
                        .build());
    }

    @BeforeEach
    void setup() {
        a = newUser();
        b = newUser();
        outsider = newUser();
        clanA = newClan(a);
        clanB = newClan(b);
        treeA = newTree(clanA);
        treeB = newTree(clanB);
        String name = "Ancestor " + UUID.randomUUID();
        source = newMember(treeB, name);
        target = newMember(treeA, name);
        source.setDateOfBirth(LocalDate.of(1970, 1, 1));
        target.setDateOfBirth(LocalDate.of(1970, 1, 1));
        source = members.saveAndFlush(source);
        target = members.saveAndFlush(target);
        child = newMember(treeB, "Child " + UUID.randomUUID());
        child.setDateOfBirth(LocalDate.of(2000, 1, 1));
        child = members.saveAndFlush(child);
        remaining = newMember(treeB, "Remaining " + UUID.randomUUID());
        secret = newMember(treeA, "Private " + UUID.randomUUID());
        sourceBranch = branch(treeB, source, null);
        childBranch = branch(treeB, child, sourceBranch);
        targetBranch = branch(treeA, target, null);
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(treeB)
                        .fromMember(source)
                        .toMember(child)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .parentRole(ParentRole.FATHER)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("Source-only private note")
                        .canonicalKey(
                                "PARENT_CHILD:"
                                        + source.getId()
                                        + ":"
                                        + child.getId()
                                        + ":BIOLOGICAL")
                        .build());
        proof =
                evidence.saveAndFlush(
                        SourceEvidence.builder()
                                .familyMember(source)
                                .title("Ancestral record")
                                .sourceType("DOCUMENT")
                                .description("Shared citation")
                                .privateObjectKey("private-source-only.pdf")
                                .fileContentType("application/pdf")
                                .fileSize(12L)
                                .build());
    }

    @Test
    void importsApprovedGenealogyAndNestedBranchesWithNewIdsAndPrivateMetadataOnly()
            throws Exception {
        long id = ready(false);
        JsonNode p = preview(id);
        assertThat(p.path("executable").asBoolean()).withFailMessage(p.toString()).isTrue();
        assertThat(p.path("newPeople").asInt()).isEqualTo(1);
        assertThat(p.path("reusedPeople").asInt()).isEqualTo(1);
        confirm(id, b, "SOURCE", p.path("hash").asText());
        confirm(id, a, "TARGET", p.path("hash").asText());
        JsonNode done = execute(id, p.path("hash").asText(), 200);
        assertThat(done.path("status").asText()).isEqualTo("COMPLETED");
        long importedChild = targetId(id, "MEMBER", child.getId());
        assertThat(importedChild).isNotEqualTo(child.getId());
        assertThat(targetId(id, "MEMBER", source.getId())).isEqualTo(target.getId());
        assertThat(members.findById(child.getId()).orElseThrow().getImportedToTreeId())
                .isEqualTo(treeA.getId());
        assertThat(members.findById(remaining.getId()).orElseThrow().isArchived()).isFalse();
        assertThat(clans.findById(clanA.getId()).orElseThrow().getOwner().getId())
                .isEqualTo(a.getId());
        assertThat(memberships.existsByUserIdAndClanId(b.getId(), clanA.getId())).isFalse();
        var copied = evidence.findById(targetId(id, "EVIDENCE", proof.getId())).orElseThrow();
        assertThat(copied.getPrivateObjectKey()).isNull();
        assertThat(copied.getFileUrl()).isNull();
        long importedBranch = targetId(id, "BRANCH", childBranch.getId());
        JsonNode graph =
                send(
                        get(
                                "/api/v1/family-trees/"
                                        + treeA.getId()
                                        + "/branches/"
                                        + importedBranch
                                        + "/graph"),
                        a,
                        null,
                        200);
        assertThat(graph.path("graph").path("nodes").findValuesAsText("id"))
                .contains(Long.toString(importedChild));
        assertThat(branches.findById(sourceBranch.getId()).orElseThrow().getStatus().name())
                .isEqualTo("ARCHIVED");
    }

    @Test
    void invitationOnlySharesDisclosedFieldsWithinThisRequest() throws Exception {
        long id = open(false);
        JsonNode r = read(id, a);
        assertThat(r.path("manifest").path("sourcePeople").size()).isEqualTo(2);
        assertThat(r.toString())
                .doesNotContain(
                        "private-source-only.pdf",
                        "Source-only private note",
                        secret.getFullName());
        send(get("/api/v1/family-members?familyTreeId=" + treeB.getId()), a, null, 404);
        send(get("/api/v1/family-trees/" + treeA.getId()), b, null, 404);
        send(get(base() + "/" + id), outsider, null, 404);
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    @Test
    void requiresBothOwnersOnTheExactPreviewAndDoesNotGrantAdminByMembership() throws Exception {
        long id = ready(false);
        JsonNode p = preview(id);
        String hash = p.path("hash").asText();
        confirm(id, b, "SOURCE", hash);
        execute(id, hash, 409);
        send(
                post(base() + "/" + id + "/confirm"),
                b,
                Map.of("expectedVersion", version(id), "side", "TARGET", "previewHash", hash),
                403);
        membership(outsider, clanA, MembershipStatus.ACTIVE);
        outsider.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
        users.saveAndFlush(outsider);
        send(get(base() + "/" + id), outsider, null, 404);
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void ownerActivityAndReloadDoNotResetConfirmations(boolean sourceFirst) throws Exception {
        long id = ready(false);
        String hash = preview(id).path("hash").asText();
        long reviewedVersion = version(id);
        confirm(id, sourceFirst ? b : a, sourceFirst ? "SOURCE" : "TARGET", hash);

        for (User owner : List.of(a, b)) {
            User updated = users.findById(owner.getId()).orElseThrow();
            updated.setLastInteractiveAt(Instant.now());
            users.saveAndFlush(updated);
        }

        JsonNode reloaded = read(id, sourceFirst ? a : b);
        assertThat(reloaded.path("previewHash").asText()).isEqualTo(hash);
        assertThat(reloaded.path("sourceConfirmed").asBoolean()).isEqualTo(sourceFirst);
        assertThat(reloaded.path("targetConfirmed").asBoolean()).isEqualTo(!sourceFirst);
        assertThat(preview(id).path("hash").asText()).isEqualTo(hash);
        send(
                post(base() + "/" + id + "/confirm"),
                sourceFirst ? a : b,
                Map.of(
                        "expectedVersion", reviewedVersion,
                        "side", sourceFirst ? "TARGET" : "SOURCE",
                        "previewHash", hash),
                200);
        JsonNode both = read(id, a);
        assertThat(both.path("sourceConfirmed").asBoolean()).isTrue();
        assertThat(both.path("targetConfirmed").asBoolean()).isTrue();
        assertThat(execute(id, hash, 200).path("status").asText()).isEqualTo("COMPLETED");
    }

    @Test
    void executingTwiceReturnsOneReceiptAndCreatesNoExtraData() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        long v = version(id);
        JsonNode result = execute(id, hash, 200);
        long count = mappings.count();
        JsonNode again =
                send(
                        post(base() + "/" + id + "/execute"),
                        a,
                        Map.of("expectedVersion", v, "previewHash", hash),
                        200);
        assertThat(again.path("result")).isEqualTo(result.path("result"));
        assertThat(mappings.count()).isEqualTo(count);
    }

    @Test
    void simultaneousExecutionCommitsOneMappingSet() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        long v = version(id);
        var pool = Executors.newFixedThreadPool(2);
        var gate = new CountDownLatch(1);
        try {
            Callable<Integer> call =
                    () -> {
                        gate.await(10, TimeUnit.SECONDS);
                        return mvc.perform(
                                        post(base() + "/" + id + "/execute")
                                                .header("Authorization", bearer(a))
                                                .contentType(MediaType.APPLICATION_JSON)
                                                .content(
                                                        json.writeValueAsString(
                                                                Map.of(
                                                                        "expectedVersion",
                                                                        v,
                                                                        "previewHash",
                                                                        hash))))
                                .andReturn()
                                .getResponse()
                                .getStatus();
                    };
            var one = pool.submit(call);
            var two = pool.submit(call);
            gate.countDown();
            assertThat(one.get(30, TimeUnit.SECONDS)).isEqualTo(200);
            assertThat(two.get(30, TimeUnit.SECONDS)).isEqualTo(200);
        } finally {
            pool.shutdownNow();
        }
        assertThat(
                        mappings.findByImportIdOrderById(id).stream()
                                .filter(m -> m.getKind().equals("MEMBER"))
                                .count())
                .isEqualTo(2);
    }

    @Test
    void sourceEditsInvalidateConfirmationsAndRequireAnewPreview() throws Exception {
        long id = ready(false);
        String old = approved(id);
        child.setBiography("An edit outside disclosed fields still changes the approved version");
        members.saveAndFlush(child);
        assertThat(read(id, a).path("sourceConfirmed").asBoolean()).isFalse();
        execute(id, old, 409);
        JsonNode current = preview(id);
        assertThat(current.path("hash").asText()).isNotEqualTo(old);
        execute(id, current.path("hash").asText(), 409);
    }

    @Test
    void ownershipEpochInvalidatesEvenAnOwnerChangedAwayAndBack() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        membership(outsider, clanA, MembershipStatus.ACTIVE);
        membership(a, clanA, MembershipStatus.ACTIVE);
        send(
                post("/api/v1/clans/" + clanA.getId() + "/transfer-ownership"),
                a,
                Map.of("newOwnerUserId", outsider.getId()),
                200);
        send(
                post("/api/v1/clans/" + clanA.getId() + "/transfer-ownership"),
                outsider,
                Map.of("newOwnerUserId", a.getId()),
                200);
        execute(id, hash, 409);
        assertThat(read(id, a).path("authorityCurrent").asBoolean()).isFalse();
    }

    @Test
    void changingDisclosureClearsBothApprovals() throws Exception {
        long id = ready(false);
        approved(id);
        disclose(id);
        assertThat(read(id, a).path("sourceConfirmed").asBoolean()).isFalse();
        assertThat(read(id, a).path("targetConfirmed").asBoolean()).isFalse();
    }

    @Test
    void includesTheWholeSelectedScopeRatherThanTheCollapsedCanvas() throws Exception {
        long id = ready(true);
        JsonNode p = preview(id);
        assertThat(p.path("sourcePeople").asInt()).isEqualTo(3);
        assertThat(p.path("newPeople").asInt()).isEqualTo(2);
        String hash = approved(id);
        execute(id, hash, 200);
        assertThat(targetId(id, "MEMBER", remaining.getId())).isPositive();
    }

    @Test
    void requiresExplicitDuplicateAndFieldDecisions() throws Exception {
        long id = ready(false);
        var body = planBody(id, false);
        var choices = (List<Map<String, Object>>) body.get("members");
        choices.set(0, Map.of("sourceId", source.getId()));
        send(put(base() + "/" + id + "/plan"), a, body, 200);
        JsonNode p = preview(id);
        assertThat(p.path("executable").asBoolean()).isFalse();
        assertThat(p.path("blockers").toString()).contains("DUPLICATE_DECISION_REQUIRED");
    }

    @Test
    void undisclosedTargetDuplicatesAreNotLeakedAndBlockUntilShared() throws Exception {
        long id = ready(false);
        secret.setFullName(child.getFullName());
        members.saveAndFlush(secret);
        JsonNode p = preview(id);
        assertThat(p.path("blockers").toString()).contains("TARGET_DUPLICATES_NOT_DISCLOSED");
        assertThat(p.path("comparison").toString())
                .doesNotContain("\"id\":" + secret.getId() + ",");
        send(get(base() + "/" + id + "/candidates"), b, null, 403);
        assertThat(send(get(base() + "/" + id + "/candidates"), a, null, 200).toString())
                .contains("\"targetId\":" + secret.getId());
    }

    @Test
    void parentDateConflictsBlockAllWrites() throws Exception {
        target.setDateOfBirth(LocalDate.of(2010, 1, 1));
        members.saveAndFlush(target);
        long id = ready(false);
        JsonNode p = preview(id);
        assertThat(p.path("blockers").toString()).contains("PARENT_DATE_CONFLICT");
        assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
    }

    @Test
    void existingRootRequiresAnExplicitExistingBranchChoice() throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        plan.put("branch", Map.of("rootSourceMemberId", source.getId(), "name", "Duplicate root"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString()).contains("BRANCH_ROOT_ALREADY_USED");
    }

    @Test
    void sourceHistoryCannotBeRestoredAndRemainingBranchStillAcceptsNewProfiles() throws Exception {
        long id = ready(false);
        execute(id, approved(id), 200);
        long v = members.findById(child.getId()).orElseThrow().getVersion();
        send(
                post(
                        "/api/v1/family-trees/"
                                + treeB.getId()
                                + "/members/"
                                + child.getId()
                                + "/restore"),
                b,
                Map.of("expectedVersion", v),
                409);
        send(
                post("/api/v1/family-members"),
                b,
                Map.of("familyTreeId", treeB.getId(), "fullName", "New remaining member"),
                201);
    }

    @Test
    void cancelledRequestWithdrawsReviewAndCannotExecute() throws Exception {
        long id = ready(false);
        String hash = approved(id);
        send(
                post(base() + "/" + id + "/cancel"),
                b,
                Map.of("expectedVersion", version(id), "reason", "Withdraw consent"),
                200);
        assertThat(read(id, a).path("manifest").isNull()).isTrue();
        execute(id, hash, 409);
    }

    @Test
    void rejectsSameClanAndForgedFieldsAndTargetsOutsideDisclosure() throws Exception {
        send(
                post(base()),
                b,
                Map.of(
                        "sourceTreeId",
                        treeB.getId(),
                        "targetClanId",
                        clanB.getId(),
                        "fields",
                        fields),
                409);
        send(
                post(base()),
                b,
                Map.of(
                        "sourceTreeId",
                        treeB.getId(),
                        "targetClanId",
                        clanA.getId(),
                        "fields",
                        fields,
                        "status",
                        "COMPLETED"),
                400);
        long id = ready(false);
        var plan = planBody(id, false);
        plan.put(
                "connection",
                Map.of(
                        "type",
                        "SAME_PERSON",
                        "sourceId",
                        source.getId(),
                        "targetId",
                        secret.getId(),
                        "evidenceIds",
                        List.of(proof.getId())));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString())
                .contains("CONNECTION_OUTSIDE_DISCLOSURE");
    }

    @Test
    void connectionPersonAndImportedBranchRootCanBeDifferent() throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        plan.put(
                "branch",
                Map.of(
                        "rootSourceMemberId",
                        child.getId(),
                        "parentBranchId",
                        targetBranch.getId(),
                        "name",
                        "Imported child branch"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        JsonNode done = execute(id, approved(id), 200);
        assertThat(done.path("result").path("branchId").asLong())
                .isEqualTo(targetId(id, "BRANCH", childBranch.getId()));
        assertThat(
                        branches.findById(done.path("result").path("branchId").asLong())
                                .orElseThrow()
                                .getRootMember()
                                .getId())
                .isEqualTo(targetId(id, "MEMBER", child.getId()));
    }

    @Test
    void unknownIntermediateGenerationsDoNotCreatePeopleOrRelationships() throws Exception {
        long id = ready(false);
        var plan = newRootPlan(id, "UNRESOLVED");
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        String hash = approved(id);
        execute(id, hash, 200);
        long newRoot = targetId(id, "MEMBER", source.getId());
        assertThat(
                        relationships.findByFamilyTreeIdAndStatus(
                                treeA.getId(), RelationshipStatus.ACCEPTED))
                .hasSize(1);
        assertThat(members.findById(newRoot).orElseThrow().getGenerationLevel()).isNull();
        assertThat(
                        branches.findById(targetId(id, "BRANCH", sourceBranch.getId()))
                                .orElseThrow()
                                .getParentBranch())
                .isNull();
    }

    @Test
    void verifiedParentConnectionAddsAnActualAcceptedEdge() throws Exception {
        target.setDateOfBirth(LocalDate.of(1940, 1, 1));
        members.saveAndFlush(target);
        long id = ready(false);
        var plan = newRootPlan(id, "PARENT_CHILD");
        plan.put(
                "branch",
                Map.of(
                        "rootSourceMemberId",
                        source.getId(),
                        "parentBranchId",
                        targetBranch.getId(),
                        "name",
                        "Imported B"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        execute(id, approved(id), 200);
        long newRoot = targetId(id, "MEMBER", source.getId());
        assertThat(
                        relationships.findByFamilyTreeIdAndStatus(
                                treeA.getId(), RelationshipStatus.ACCEPTED))
                .anyMatch(
                        e ->
                                e.getFromMember().getId().equals(target.getId())
                                        && e.getToMember().getId().equals(newRoot));
    }

    @Test
    void newPeopleMustFitTheDestinationQuotaBeforeAnyDataIsWritten() throws Exception {
        long id = ready(false);
        var policy = settings.findById(1L).orElseThrow();
        int previous = policy.getFreeMaxMembers();
        try {
            policy.setFreeMaxMembers(2);
            settings.saveAndFlush(policy);
            JsonNode p = preview(id);
            assertThat(p.path("blockers").toString()).contains("TARGET_MEMBER_QUOTA_EXCEEDED");
            assertThat(mappings.findByImportIdOrderById(id)).isEmpty();
        } finally {
            var restored = settings.findById(1L).orElseThrow();
            restored.setFreeMaxMembers(previous);
            settings.saveAndFlush(restored);
        }
    }

    @Test
    void refusesToPublishImportedFactsThroughAnAlreadyPublishedTargetWebsite() throws Exception {
        long id = ready(false);
        var website =
                ClanWebsite.builder()
                        .clan(clanA)
                        .slug("import-" + UUID.randomUUID())
                        .isPublished(true)
                        .selectionJson(
                                json.writeValueAsString(Map.of("treeIds", List.of(treeA.getId()))))
                        .build();
        websites.saveAndFlush(website);
        assertThat(preview(id).path("blockers").toString())
                .contains("TARGET_WEBSITE_DISCLOSURE_REQUIRES_RESOLUTION");
    }

    @Test
    void reusedProfilesAllRequireIdentityProofAndSourceFieldChangesRequireEvidence()
            throws Exception {
        long id = ready(false);
        var plan = planBody(id, false);
        var choices = (List<Map<String, Object>>) plan.get("members");
        Map<String, Object> fieldsChoice = new HashMap<>();
        fields.forEach(f -> fieldsChoice.put(f, Map.of("take", "TARGET")));
        choices.set(
                1,
                Map.of(
                        "sourceId",
                        child.getId(),
                        "targetId",
                        secret.getId(),
                        "fields",
                        fieldsChoice));
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        fields,
                        "memberIds",
                        List.of(target.getId(), secret.getId())),
                200);
        plan.put("expectedVersion", version(id));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString()).contains("IDENTITY_EVIDENCE_REQUIRED");
    }

    @Test
    void ancestryCycleIsDetectedAcrossDestinationAndImportedRelationships() throws Exception {
        target.setDateOfBirth(null);
        members.saveAndFlush(target);
        relationships.saveAndFlush(
                FamilyRelationship.builder()
                        .familyTree(treeA)
                        .fromMember(secret)
                        .toMember(target)
                        .relationshipType(RelationshipType.PARENT_CHILD)
                        .parentRole(ParentRole.FATHER)
                        .parentageKind(ParentageKind.BIOLOGICAL)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("Existing target relationship evidence")
                        .canonicalKey(
                                "PARENT_CHILD:"
                                        + secret.getId()
                                        + ":"
                                        + target.getId()
                                        + ":BIOLOGICAL")
                        .build());
        long id = ready(false);
        var plan = planBody(id, false);
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        fields,
                        "memberIds",
                        List.of(target.getId(), secret.getId())),
                200);
        Map<String, Object> decisions = new HashMap<>();
        fields.forEach(f -> decisions.put(f, Map.of("take", "TARGET")));
        ((List<Map<String, Object>>) plan.get("members"))
                .set(
                        1,
                        Map.of(
                                "sourceId",
                                child.getId(),
                                "targetId",
                                secret.getId(),
                                "fields",
                                decisions,
                                "identityEvidenceIds",
                                List.of(proof.getId()),
                                "identityReason",
                                "Confirmed by shared record"));
        plan.put("expectedVersion", version(id));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        assertThat(preview(id).path("blockers").toString()).contains("ANCESTRY_CYCLE");
    }

    @Test
    void privacyRemovalStopsFurtherDisclosureAndImport() throws Exception {
        long id = ready(false);
        child.setErasurePending(true);
        members.saveAndFlush(child);
        JsonNode r = read(id, a);
        assertThat(r.path("manifest").toString()).doesNotContain(child.getFullName());
        assertThat(preview(id).path("blockers").toString()).contains("SOURCE_MEMBER_UNAVAILABLE");
    }

    @Test
    void explicitAliasDisclosureCopiesNamesAndKeepsAliasIdMappings() throws Exception {
        var alias =
                aliasNames.saveAndFlush(
                        MemberName.builder()
                                .member(child)
                                .value("Alias of child")
                                .normalizedValue("alias of child")
                                .nameType("ALIAS")
                                .visibility(GenealogyVisibility.RESTRICTED)
                                .build());
        long id = ready(false);
        List<String> shared = new ArrayList<>(fields);
        shared.add("names");
        send(
                put(base() + "/" + id + "/disclosure"),
                b,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "SOURCE",
                        "fields",
                        shared,
                        "evidenceIds",
                        List.of(proof.getId())),
                200);
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        shared,
                        "memberIds",
                        List.of(target.getId())),
                200);
        var plan = planBody(id, false);
        var choice =
                (Map<String, Object>)
                        ((List<Map<String, Object>>) plan.get("members")).get(0).get("fields");
        choice.put("names", Map.of("take", "TARGET"));
        send(put(base() + "/" + id + "/plan"), a, plan, 200);
        execute(id, approved(id), 200);
        assertThat(aliasNames.findByMemberId(targetId(id, "MEMBER", child.getId())))
                .anyMatch(n -> n.getValue().equals("Alias of child"));
        assertThat(targetId(id, "NAME", alias.getId())).isPositive();
    }

    @Test
    void pendingProposalsAreReportedWithoutCopyingTheirPayload() throws Exception {
        long id = ready(false);
        proposals.saveAndFlush(
                ChangeProposal.builder()
                        .familyTree(treeB)
                        .subjectMember(child)
                        .proposer(b)
                        .title("Pending private edit")
                        .payloadJson("{\"private\":\"proposal-secret\"}")
                        .action(ProposalAction.PATCH_MEMBER)
                        .status(ChangeProposalStatus.PENDING)
                        .build());
        JsonNode p = preview(id);
        assertThat(p.path("blockers").toString()).contains("OPEN_CHANGE_PROPOSALS");
        assertThat(p.toString()).doesNotContain("proposal-secret");
    }

    private Map<String, Object> newRootPlan(long id, String kind) throws Exception {
        var plan = planBody(id, false);
        ((List<Map<String, Object>>) plan.get("members"))
                .set(0, Map.of("sourceId", source.getId()));
        plan.put(
                "distinctPairs",
                List.of(
                        Map.of(
                                "sourceId",
                                source.getId(),
                                "targetId",
                                target.getId(),
                                "reason",
                                "Different people with the same name")));
        plan.put(
                "connection",
                Map.of(
                        "type",
                        kind,
                        "sourceId",
                        source.getId(),
                        "targetId",
                        target.getId(),
                        "kind",
                        "BIOLOGICAL",
                        "role",
                        "FATHER",
                        "evidenceIds",
                        List.of(proof.getId()),
                        "note",
                        "Intermediate generations remain unconfirmed"));
        plan.put("branch", Map.of("rootSourceMemberId", source.getId(), "name", "Imported B"));
        return plan;
    }

    private String base() {
        return "/api/v1/genealogy-imports";
    }

    private FamilyBranch branch(FamilyTree tree, FamilyMember root, FamilyBranch parent) {
        var row = new FamilyBranch();
        row.setTree(tree);
        row.setRootMember(root);
        row.setParentBranch(parent);
        row.setName("Branch " + UUID.randomUUID());
        return branches.saveAndFlush(row);
    }

    private long open(boolean whole) throws Exception {
        var body =
                new HashMap<String, Object>(
                        Map.of(
                                "sourceTreeId",
                                treeB.getId(),
                                "targetClanId",
                                clanA.getId(),
                                "fields",
                                fields,
                                "evidenceIds",
                                List.of(proof.getId())));
        if (!whole) {
            body.put("sourceBranchId", sourceBranch.getId());
        }
        return send(post(base()), b, body, 201).path("id").asLong();
    }

    @Test
    void diagramsExposeOnlyAcceptedEdgesBetweenDisclosedAvailableProfiles() throws Exception {
        relationships.saveAndFlush(FamilyRelationship.builder()
                .familyTree(treeA).fromMember(target).toMember(secret)
                .relationshipType(RelationshipType.PARENT_CHILD)
                .parentageKind(ParentageKind.BIOLOGICAL).parentRole(ParentRole.FATHER)
                .status(RelationshipStatus.ACCEPTED).sourceNote("Do not share this note")
                .canonicalKey("PARENT_CHILD:" + target.getId() + ":" + secret.getId() + ":BIOLOGICAL")
                .build());
        long id = ready(false);
        JsonNode manifest = read(id, a).path("manifest");
        assertThat(manifest.path("sourceEdges")).hasSize(1);
        assertThat(manifest.path("sourceEdges").get(0).path("fromMemberId").asLong()).isEqualTo(source.getId());
        assertThat(manifest.path("sourceEdges").get(0).path("toMemberId").asLong()).isEqualTo(child.getId());
        assertThat(manifest.path("sourceEdges").get(0).size()).isEqualTo(4);
        assertThat(manifest.path("targetEdges")).isEmpty();
        discloseTargets(id, List.of(target.getId(), secret.getId()));
        JsonNode shared = read(id, b).path("manifest");
        assertThat(shared.path("targetEdges")).hasSize(1);
        assertThat(shared.toString()).doesNotContain("Do not share this note", "private-source-only.pdf");
        secret.setArchived(true);
        members.saveAndFlush(secret);
        assertThat(read(id, b).path("manifest").path("targetEdges")).isEmpty();
    }

    private long ready(boolean whole) throws Exception {
        long id = open(whole);
        send(post(base() + "/" + id + "/accept"), a, Map.of("expectedVersion", version(id)), 200);
        disclose(id);
        send(put(base() + "/" + id + "/plan"), a, planBody(id, whole), 200);
        return id;
    }

    private void disclose(long id) throws Exception {
        send(
                put(base() + "/" + id + "/disclosure"),
                a,
                Map.of(
                        "expectedVersion",
                        version(id),
                        "side",
                        "TARGET",
                        "targetTreeId",
                        treeA.getId(),
                        "fields",
                        fields,
                        "memberIds",
                        List.of(target.getId()),
                        "evidenceIds",
                        List.of()),
                200);
    }

    private Map<String, Object> planBody(long id, boolean whole) throws Exception {
        Map<String, Object> choose = new HashMap<>();
        fields.forEach(f -> choose.put(f, Map.of("take", "TARGET")));
        List<Map<String, Object>> list = new ArrayList<>();
        list.add(Map.of("sourceId", source.getId(), "targetId", target.getId(), "fields", choose));
        list.add(Map.of("sourceId", child.getId()));
        if (whole) {
            list.add(Map.of("sourceId", remaining.getId()));
        }
        Map<String, String> deps = new HashMap<>();
        for (String key :
                List.of(
                        "memberships",
                        "accountLinks",
                        "media",
                        "events",
                        "website",
                        "finance",
                        "subscriptions",
                        "boundaryRelationships")) {
            deps.put(key, "KEEP_SOURCE");
        }
        return new HashMap<>(
                Map.of(
                        "expectedVersion",
                        version(id),
                        "members",
                        list,
                        "connection",
                        Map.of(
                                "type",
                                "SAME_PERSON",
                                "sourceId",
                                source.getId(),
                                "targetId",
                                target.getId(),
                                "evidenceIds",
                                List.of(proof.getId())),
                        "branch",
                        Map.of(
                                "rootSourceMemberId",
                                source.getId(),
                                "existingBranchId",
                                targetBranch.getId()),
                        "visibility",
                        "MEMBERS_ONLY",
                        "dependencies",
                        deps));
    }

    private JsonNode read(long id, User actor) throws Exception {
        return send(get(base() + "/" + id), actor, null, 200);
    }

    private long version(long id) throws Exception {
        return read(id, a).path("version").asLong();
    }

    private JsonNode preview(long id) throws Exception {
        return send(
                post(base() + "/" + id + "/preview"),
                a,
                Map.of("expectedVersion", version(id)),
                200);
    }

    private void confirm(long id, User actor, String side, String hash) throws Exception {
        send(
                post(base() + "/" + id + "/confirm"),
                actor,
                Map.of("expectedVersion", version(id), "side", side, "previewHash", hash),
                200);
    }

    private String approved(long id) throws Exception {
        JsonNode p = preview(id);
        assertThat(p.path("executable").asBoolean()).withFailMessage(p.toString()).isTrue();
        String hash = p.path("hash").asText();
        confirm(id, b, "SOURCE", hash);
        confirm(id, a, "TARGET", hash);
        return hash;
    }

    private JsonNode execute(long id, String hash, int status) throws Exception {
        return send(
                post(base() + "/" + id + "/execute"),
                a,
                Map.of("expectedVersion", version(id), "previewHash", hash),
                status);
    }

    private long targetId(long id, String kind, Long sourceId) {
        return mappings.findByImportIdOrderById(id).stream()
                .filter(m -> m.getKind().equals(kind) && m.getSourceId().equals(sourceId))
                .findFirst()
                .orElseThrow()
                .getTargetId();
    }

    private JsonNode send(
            MockHttpServletRequestBuilder request, User actor, Object body, int expected)
            throws Exception {
        request.header("Authorization", bearer(actor));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        var response = mvc.perform(request).andReturn().getResponse();
        assertThat(response.getStatus())
                .withFailMessage(
                        "Expected %s got %s: %s",
                        expected, response.getStatus(), response.getContentAsString())
                .isEqualTo(expected);
        return response.getContentAsString().isBlank()
                ? json.nullNode()
                : json.readTree(response.getContentAsByteArray()).path("data");
    }
}
