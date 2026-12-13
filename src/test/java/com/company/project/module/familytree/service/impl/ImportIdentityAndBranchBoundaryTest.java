package com.company.project.module.familytree.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyImport;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.support.GenealogyImportAccess;
import com.company.project.module.familytree.support.GenealogyImportInventory;
import com.company.project.module.familytree.support.GenealogyImportProfiles;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.familytree.validator.MemberProfileValidator;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Identity/disclosure and branch placement decisions; profile validation and locking have separate tests. */
class ImportIdentityAndBranchBoundaryTest {
    private final ObjectMapper json = new ObjectMapper().findAndRegisterModules();
    private final GenealogyImportInventory inventory = mock(GenealogyImportInventory.class);
    private final GenealogyImportAccess access = mock(GenealogyImportAccess.class);
    private final SubscriptionEntitlementService quota = mock(SubscriptionEntitlementService.class);
    private final EntityManager em = mock(EntityManager.class);
    private final GenealogyImportProfiles profiles = new GenealogyImportProfiles(mock(MemberNameRepository.class),
            mock(MemberProfileValidator.class), json);
    private final GenealogyImportPlanning planner = new GenealogyImportPlanning(inventory, access, profiles,
            mock(FamilyRelationshipInvariantService.class), mock(VietnamConsanguinityChecker.class), quota, em,
            json);
    private final Clan sourceClan = Clan.builder().id(10L).owner(User.builder().id(11L).build()).build();
    private final Clan targetClan = Clan.builder().id(20L).owner(User.builder().id(21L).build()).build();
    private final FamilyTree sourceTree = FamilyTree.builder().id(100L).clan(sourceClan).build();
    private final FamilyTree targetTree = FamilyTree.builder().id(200L).clan(targetClan).build();
    private final GenealogyImport request = new GenealogyImport();
    private FamilyMember source;
    private FamilyMember target;
    private ObjectNode plan;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setup() {
        source = member(1, sourceTree, "Synthetic source");
        target = member(2, targetTree, "Distinct target");
        request.setId(3L);
        request.setSourceClanId(10L);
        request.setTargetClanId(20L);
        request.setSourceTreeId(100L);
        request.setTargetTreeId(200L);
        request.setSourceOwnerId(11L);
        request.setTargetOwnerId(21L);
        request.setStatus("REVIEW");
        request.setSourceDisclosureJson("{\"fields\":[\"fullName\"],\"evidenceIds\":[]}");
        request.setTargetDisclosureJson("{\"fields\":[\"fullName\"],\"memberIds\":[2],\"evidenceIds\":[]}");
        plan = json.createObjectNode().put("expectedVersion", 0).put("visibility", "RESTRICTED");
        plan.putArray("members").addObject().put("sourceId", 1);
        plan.putObject("connection").put("type", "UNRESOLVED").put("sourceId", 1).put("targetId", 2).put("note", "Synthetic unknown origin");
        plan.putObject("branch").put("rootSourceMemberId", 1).put("name", "Synthetic imported branch");
        var dependencies = plan.putObject("dependencies");
        GenealogyImportPlanning.DEPENDENCIES.forEach(key -> dependencies.put(key, "KEEP_SOURCE"));
        when(inventory.scope(eq(request), any())).thenAnswer(call -> scope());
        when(inventory.members(200L)).thenReturn(List.of(target));
        when(inventory.hash(any())).thenReturn("a".repeat(64));
        when(inventory.fact(any())).thenReturn(Map.of("synthetic", true));
        when(access.clan(10L)).thenReturn(sourceClan);
        when(access.clan(20L)).thenReturn(targetClan);
        when(access.tree(100L)).thenReturn(sourceTree);
        when(access.tree(200L)).thenReturn(targetTree);
        when(quota.memberLimitForImport(20L)).thenReturn(100);
        when(em.createQuery(anyString(), any(Class.class))).thenAnswer(call -> {
            TypedQuery<Object> query = mock(TypedQuery.class, RETURNS_SELF);
            when(query.getResultList()).thenReturn(List.of());
            when(query.getSingleResult()).thenReturn(0L);
            return query;
        });
    }

    @Test
    void aCompleteNewIdentityPlanProjectsOnlyDisclosedFieldsIntoARestrictedBranch() {
        var result = build();
        assertThat(result.preview().blockers()).isEmpty();
        assertThat(result.preview().executable()).isTrue();
        assertThat(result.people().get(1L).getId()).isEqualTo(-1L);
        assertThat(result.people().get(1L).getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
        assertThat(result.people().get(1L).getBiography()).isNull();
        assertThat(result.branches()).singleElement().satisfies(branch -> assertThat(branch.root().getId()).isEqualTo(-1L));
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "merged", "erasure", "removed", "already-imported"})
    void unavailableSourcePeopleCannotBecomeAnExecutablePlan(String defect) {
        unavailable(source, defect);
        assertThat(build().preview().blockers()).contains("SOURCE_MEMBER_UNAVAILABLE:1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"absent", "undisclosed", "archived", "merged", "erasure", "removed", "already-imported"})
    void reusingATargetIdentityRequiresItsCurrentAvailabilityAndExplicitDisclosure(String defect) {
        choice().put("targetId", defect.equals("absent") ? 99 : 2);
        if (defect.equals("undisclosed")) {
            request.setTargetDisclosureJson("{\"fields\":[\"fullName\"],\"memberIds\":[]}");
        } else if (!defect.equals("absent")) {
            unavailable(target, defect);
        }
        assertThat(build().preview().blockers()).contains("TARGET_MEMBER_UNAVAILABLE");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "null-source", "unknown-source", "duplicate"})
    void everySourcePersonNeedsExactlyOneDecisionInsideTheDisclosedScope(String defect) {
        if (defect.equals("missing")) {
            plan.putArray("members");
        } else if (defect.equals("null-source")) {
            choice().putNull("sourceId");
        } else if (defect.equals("unknown-source")) {
            choice().put("sourceId", 99);
        } else {
            plan.withArray("members").add(choice().deepCopy());
        }
        assertThat(build().preview().blockers()).contains(defect.equals("missing") ? "MEMBER_DECISION_REQUIRED:1" : "INVALID_MEMBER_DECISION");
    }

    @ParameterizedTest
    @ValueSource(strings = {"fields-not-disclosed", "no-identity", "no-field-decision", "invalid-take", "field-needs-evidence", "extra-field"})
    void identityReuseRequiresDisclosedFieldsAndEvidenceForChangedSourceFacts(String defect) {
        choice().put("targetId", 2);
        choice().putObject("fields").putObject("fullName").put("take", "TARGET");
        choice().put("identityReason", "Synthetic identity explanation");
        choice().putArray("identityEvidenceIds").add(5);
        shareEvidence();
        if (defect.equals("fields-not-disclosed")) {
            request.setTargetDisclosureJson("{\"fields\":[],\"memberIds\":[2]}");
        } else if (defect.equals("no-identity")) {
            choice().putArray("identityEvidenceIds");
        } else if (defect.equals("no-field-decision")) {
            choice().putObject("fields");
        } else if (defect.equals("invalid-take")) {
            ((ObjectNode) choice().path("fields").path("fullName")).put("take", "MIX");
        } else if (defect.equals("field-needs-evidence")) {
            ((ObjectNode) choice().path("fields").path("fullName")).put("take", "SOURCE");
        } else {
            ((ObjectNode) choice().path("fields")).putObject("biography").put("take", "TARGET");
        }
        String blocker = switch (defect) {
            case "fields-not-disclosed" -> "TARGET_FIELDS_NOT_DISCLOSED";
            case "no-identity" -> "IDENTITY_EVIDENCE_REQUIRED:1";
            case "no-field-decision", "invalid-take" -> "FIELD_DECISION_REQUIRED:1:fullName";
            case "field-needs-evidence" -> "FIELD_EVIDENCE_REQUIRED:1:fullName";
            default -> "UNDISCLOSED_FIELD_DECISION";
        };
        assertThat(build().preview().blockers()).contains(blocker);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-branch", "missing-connection", "missing-visibility", "invalid-visibility", "missing-dependencies", "incomplete-dependencies", "wrong-dependency"})
    void aPlanCannotOmitPlacementVisibilityOrExplicitKeepSourceDependencyDecisions(String defect) {
        switch (defect) {
            case "missing-branch" -> plan.remove("branch");
            case "missing-connection" -> plan.remove("connection");
            case "missing-visibility" -> plan.remove("visibility");
            case "invalid-visibility" -> plan.put("visibility", "PUBLIC");
            case "missing-dependencies" -> plan.remove("dependencies");
            case "incomplete-dependencies" -> ((ObjectNode) plan.path("dependencies")).remove("finance");
            case "wrong-dependency" -> ((ObjectNode) plan.path("dependencies")).put("finance", "COPY");
            default -> throw new IllegalArgumentException(defect);
        }
        assertThat(build().preview().blockers()).contains(defect.contains("dependencies") || defect.equals("wrong-dependency")
                ? "DEPENDENCY_DECISIONS_REQUIRED" : defect.equals("invalid-visibility") ? "INVALID_TARGET_VISIBILITY" : "IMPORT_PLAN_REQUIRED");
    }

    @ParameterizedTest
    @CsvSource({"root,BRANCH_ROOT_OUTSIDE_SCOPE", "name-null,BRANCH_NAME_REQUIRED", "name-blank,BRANCH_NAME_REQUIRED", "name-long,BRANCH_NAME_REQUIRED",
            "parent-missing,INVALID_TARGET_PARENT_BRANCH", "parent-inactive,INVALID_TARGET_PARENT_BRANCH", "parent-unrelated,BRANCH_ROOT_NOT_DESCENDANT"})
    void aNewBranchNeedsAnInScopeRootANameAndAnActiveAncestorParent(String defect, String blocker) {
        ObjectNode branch = (ObjectNode) plan.path("branch");
        switch (defect) {
            case "root" -> branch.put("rootSourceMemberId", 99);
            case "name-null" -> branch.putNull("name");
            case "name-blank" -> branch.put("name", " ");
            case "name-long" -> branch.put("name", "a".repeat(256));
            default -> {
                branch.put("parentBranchId", 60);
                if (!defect.equals("parent-missing")) {
                    var parent = new FamilyBranch();
                    parent.setId(60L);
                    parent.setTree(targetTree);
                    parent.setRootMember(target);
                    parent.setName("Synthetic parent branch");
                    parent.setStatus(defect.equals("parent-inactive") ? BranchStatus.ARCHIVED : BranchStatus.ACTIVE);
                    when(inventory.branches(200L)).thenReturn(List.of(parent));
                }
            }
        }
        assertThat(build().preview().blockers()).contains(blocker);
    }

    private void shareEvidence() {
        request.setSourceDisclosureJson("{\"fields\":[\"fullName\"],\"evidenceIds\":[5]}");
        when(inventory.dependencies(Set.of(1L))).thenReturn(Map.of("SourceEvidence", List.of(SourceEvidence.builder()
                .id(5L).familyMember(source).title("Synthetic identity evidence").sourceType("DOCUMENT").build())));
    }

    private ObjectNode choice() {
        return (ObjectNode) plan.path("members").get(0);
    }

    private GenealogyImportPlanning.Build build() {
        request.setPlanJson(planner.write(plan));
        return planner.build(request);
    }

    private GenealogyImportInventory.Scope scope() {
        return new GenealogyImportInventory.Scope(List.of(source), List.of(), List.of(), List.of(), Set.of(1L));
    }

    private FamilyMember member(long id, FamilyTree tree, String name) {
        return FamilyMember.builder().id(id).familyTree(tree).fullName(name).gender(Gender.UNKNOWN).lifeStatus(LifeStatus.UNKNOWN)
                .visibility(GenealogyVisibility.RESTRICTED).build();
    }

    private void unavailable(FamilyMember member, String defect) {
        switch (defect) {
            case "archived" -> member.setArchived(true);
            case "merged" -> member.setMergedInto(FamilyMember.builder().id(99L).build());
            case "erasure" -> member.setErasurePending(true);
            case "removed" -> member.setDirectIdentifiersRemoved(true);
            case "already-imported" -> member.setImportedToTreeId(999L);
            default -> throw new IllegalArgumentException(defect);
        }
    }
}
