package com.company.project.module.familytree.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.UUID;

@SpringBootTest
@AutoConfigureMockMvc
class FamilyKinshipIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository relationships;
    private User owner, reader;
    private FamilyTree tree;
    private FamilyMember a, b;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        membership(reader, clan, MembershipStatus.ACTIVE);
        a = newMember(tree, "A");
        b = newMember(tree, "B");
    }

    @Test
    void adoptionIsIncludedEvenForLegacyBloodRequestsAndShowsTemporalUncertainty() throws Exception {
        save(
                RelationshipType.PARENT_CHILD,
                ParentageKind.ADOPTIVE,
                ParentRole.FATHER,
                null,
                null,
                null);
        query("BLOOD", null, reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("FAMILY"))
                .andExpect(jsonPath("$.data.relations[0].basis").value("ADOPTIVE"));
        query("FAMILY", null, reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("AMBIGUOUS"))
                .andExpect(jsonPath("$.data.relations[0].toCallsFrom").value("cha nuôi"))
                .andExpect(jsonPath("$.data.relations[0].temporalState").value("POSSIBLY_ACTIVE"));
    }

    @ParameterizedTest
    @EnumSource(ParentageKind.class)
    void defaultTreeAndClanSearchIncludeEveryParentageKind(ParentageKind kind) throws Exception {
        save(RelationshipType.PARENT_CHILD, kind, ParentRole.FATHER, null, null, null);
        query(null, null, reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("FAMILY"))
                .andExpect(jsonPath("$.data.relations[0].basis").value(kind.name()));
        for (String mode : new String[] {"FAMILY", "BLOOD"}) {
            mvc.perform(get("/api/v1/clans/" + tree.getClan().getId() + "/kinship")
                            .header("Authorization", bearer(reader))
                            .param("settingsTreeId", tree.getId().toString())
                            .param("fromMemberId", a.getId().toString())
                            .param("toMemberId", b.getId().toString())
                            .param("mode", mode))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.mode").value("FAMILY"))
                    .andExpect(jsonPath("$.data.relations[0].basis").value(kind.name()));
        }
    }

    @Test
    void biologicalResultDoesNotHideOtherRecordedFamilyRelations() throws Exception {
        save(RelationshipType.PARENT_CHILD, ParentageKind.BIOLOGICAL, ParentRole.FATHER, null, null, null);
        save(RelationshipType.GUARDIAN, null, null, null, null, null);
        query(null, null, reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.relations.length()").value(2))
                .andExpect(jsonPath("$.data.relations[0].basis").value("BIOLOGICAL"))
                .andExpect(jsonPath("$.data.relations[1].basis").value("GUARDIAN"));
    }

    @Test
    void defaultSearchIncludesMarriage() throws Exception {
        save(RelationshipType.SPOUSE, null, null, PartnershipState.ACTIVE, null, null);
        query(null, null, reader)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.mode").value("FAMILY"))
                .andExpect(jsonPath("$.data.relations[0].type").value("PARTNERSHIP"));
    }

    @Test
    void historicalEpisodesRespectAsOf() throws Exception {
        save(
                RelationshipType.SPOUSE,
                null,
                null,
                PartnershipState.DIVORCED,
                "1980-01-01",
                "2000-01-01");
        query("FAMILY", "1990-01-01", reader)
                .andExpect(status().isOk())
                .andExpect(
                        jsonPath("$.data.relations[0].temporalState").value("DEFINITELY_ACTIVE"));
        query("FAMILY", "2010-01-01", reader)
                .andExpect(jsonPath("$.data.status").value("UNDETERMINED"));
        query("FAMILY", null, reader)
                .andExpect(jsonPath("$.data.relations[0].temporalState").value("HISTORICAL"));
    }

    @Test
    void missingPersonAndSeparationAreNotAutomaticallyDivorce() throws Exception {
        a.setLifeStatus(LifeStatus.MISSING);
        members.saveAndFlush(a);
        save(RelationshipType.SPOUSE, null, null, PartnershipState.SEPARATED, null, null);
        query("FAMILY", null, reader)
                .andExpect(
                        jsonPath("$.data.relations[0].temporalState").value("DEFINITELY_ACTIVE"));
    }

    @Test
    void knownDeathConstrainsPastQueryAndPathNodesLabelArchive() throws Exception {
        a.setLifeStatus(LifeStatus.DECEASED);
        a.setDateOfDeath(LocalDate.of(1990, 1, 1));
        members.saveAndFlush(a);
        save(
                RelationshipType.SPOUSE,
                null,
                null,
                PartnershipState.ACTIVE,
                "1980-01-01",
                "2020-01-01");
        query("FAMILY", "2000-01-01", reader)
                .andExpect(jsonPath("$.data.status").value("UNDETERMINED"));
        query("FAMILY", null, reader)
                .andExpect(jsonPath("$.data.relations[0].temporalState").value("HISTORICAL"))
                .andExpect(jsonPath("$.data.pathNodes[0].lifeStatus").value("DECEASED"));
    }

    @Test
    void privatePartnershipCannotRevealAffiliationOrCount() throws Exception {
        var edge = save(RelationshipType.SPOUSE, null, null, PartnershipState.ACTIVE, null, null);
        edge.setVisibility(GenealogyVisibility.RESTRICTED);
        relationships.saveAndFlush(edge);
        query("FAMILY", null, reader)
                .andExpect(jsonPath("$.data.status").value("UNDETERMINED"))
                .andExpect(jsonPath("$.data.relations.length()").value(0));
        query("FAMILY", null, owner).andExpect(jsonPath("$.data.status").value("RESOLVED"));
    }

    @Test
    void modeAndDateAreValidated() throws Exception {
        query("INVALID", null, reader).andExpect(status().isBadRequest());
        query("FAMILY", "2020-50-50", reader).andExpect(status().isBadRequest());
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/kinship";
    }

    private ResultActions query(String mode, String asOf, User caller) throws Exception {
        var request =
                get(route())
                        .header("Authorization", bearer(caller))
                        .param("fromMemberId", a.getId().toString())
                        .param("toMemberId", b.getId().toString());
        if (mode != null) {
            request.param("mode", mode);
        }
        if (asOf != null) {
            request.param("asOf", asOf);
        }
        return mvc.perform(request);
    }

    private FamilyRelationship save(
            RelationshipType type,
            ParentageKind kind,
            ParentRole role,
            PartnershipState state,
            String start,
            String end) {
        var edge =
                FamilyRelationship.builder()
                        .familyTree(tree)
                        .fromMember(a)
                        .toMember(b)
                        .relationshipType(type)
                        .parentageKind(kind)
                        .parentRole(role)
                        .partnershipState(state)
                        .status(RelationshipStatus.ACCEPTED)
                        .sourceNote("fixture có nguồn")
                        .episode(
                                kind == ParentageKind.BIOLOGICAL
                                        ? null
                                        : UUID.randomUUID().toString())
                        .validFrom(
                                start == null ? null : GenealogyDate.exact(LocalDate.parse(start)))
                        .validUntil(end == null ? null : GenealogyDate.exact(LocalDate.parse(end)))
                        .canonicalKey("fixture-" + UUID.randomUUID())
                        .build();
        return relationships.saveAndFlush(edge);
    }
}
