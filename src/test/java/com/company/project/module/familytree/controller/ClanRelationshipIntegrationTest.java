package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.entity.FamilyRelationship;
import java.util.concurrent.ConcurrentHashMap;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.user.entity.User;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.ResultActions;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ClanRelationshipIntegrationTest extends GenealogyTestFixture {
    @Autowired FamilyRelationshipRepository edges;
    User owner, reader;
    Clan clan;
    FamilyTree first, second, third;
    FamilyMember a, b, c;

    @BeforeEach
    void setupClan() {
        owner = newUser();
        reader = newUser();
        clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        first = newTree(clan);
        second = newTree(clan);
        third = newTree(clan);
        a = newMember(first, "A");
        b = newMember(second, "B");
        c = newMember(third, "C");
    }

    @Test
    void clanPickerSearchesAndPaginatesWithTreeOrigins() throws Exception {
        var x = newMember(first,"Nguyễn Văn An");
        var y = newMember(second,"Nguyễn Văn An");
        newMember(newTree(newClan(owner)),"Nguyễn Văn An");
        String route = "/api/v1/clans/"+clan.getId()+"/family-members";
        mvc.perform(get(route).header("Authorization",bearer(reader)).param("q","nguyen van an").param("size","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[0].member.id").value(x.getId()))
                .andExpect(jsonPath("$.data.content[0].treeId").value(first.getId()));
        mvc.perform(get(route).header("Authorization",bearer(reader)).param("q","nguyen van an").param("size","1").param("page","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].member.id").value(y.getId()));
        mvc.perform(get(route).header("Authorization",bearer(reader)).param("q","nguyen").param("treeId",second.getId().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void clanPickerEnforcesVisibilityScopeAndInputBounds() throws Exception {
        b.setVisibility(GenealogyVisibility.RESTRICTED);
        b = members.saveAndFlush(b);
        c.setArchived(true);
        c = members.saveAndFlush(c);
        String route = "/api/v1/clans/"+clan.getId()+"/family-members";
        mvc.perform(get(route).header("Authorization",bearer(reader))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(get(route).header("Authorization",bearer(owner))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));
        mvc.perform(get(route).header("Authorization",bearer(newUser()))).andExpect(status().isNotFound());
        var foreign = newTree(newClan(owner));
        mvc.perform(get(route).header("Authorization",bearer(owner)).param("treeId",foreign.getId().toString()))
                .andExpect(status().isNotFound());
        mvc.perform(get(route).header("Authorization",bearer(owner)).param("size","101"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(route).header("Authorization",bearer(owner)).param("includeArchived","true"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void parentPathAcrossThreeTreesResolvesBothDirections() throws Exception {
        create(parent(a, b)).andExpect(status().isCreated());
        create(parent(b, c)).andExpect(status().isCreated());
        query(reader, a, c, "BLOOD").andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.pathNodes.length()").value(3))
                .andExpect(jsonPath("$.data.pathEdges.length()").value(2))
                .andExpect(jsonPath("$.data.memberTreeIds['" + b.getId() + "']").value(second.getId()));
        query(reader, c, a, "BLOOD").andExpect(jsonPath("$.data.status").value("RESOLVED"));
        assertThat(trees.findById(first.getId()).orElseThrow().getVersion()).isGreaterThan(first.getVersion());
        assertThat(trees.findById(second.getId()).orElseThrow().getVersion()).isGreaterThan(second.getVersion());
    }

    @Test
    void fiveGenerationsUseTheSameResolverAcrossTrees() throws Exception {
        var d = newMember(first, "D");
        var e = newMember(second, "E");
        var f = newMember(third, "F");
        for (var pair : new FamilyMember[][] {{a,b}, {b,c}, {c,d}, {d,e}, {e,f}}) {
            create(parent(pair[0], pair[1])).andExpect(status().isCreated());
        }
        // Readers see the direct chain; private co-parent assertions stay outside their graph.
        query(reader, a, f, "BLOOD").andExpect(jsonPath("$.data.status").value("RESOLVED"))
                .andExpect(jsonPath("$.data.mode").value("FAMILY"))
                .andExpect(jsonPath("$.data.pathNodes.length()").value(6));
        query(reader, f, a, "BLOOD").andExpect(jsonPath("$.data.status").value("RESOLVED"));
        query(reader, e, a, "BLOOD").andExpect(jsonPath("$.data.status").value("RESOLVED"));
        // The unified family search also explores the owner's private co-parent paths.
        query(owner, a, f, "BLOOD").andExpect(jsonPath("$.data.status").value("SEARCH_LIMIT_REACHED"))
                .andExpect(jsonPath("$.data.limitReached").value(true));
    }

    @Test
    void spouseIsCanonicalAndLegacyBloodQueryUsesUnifiedFamilySearch() throws Exception {
        var data = parent(b, a);
        data.remove("parentRole");
        data.remove("parentageKind");
        data.put("relationshipType", "SPOUSE");
        data.put("episode", "marriage");
        data.put("partnershipState", "ACTIVE");
        create(data).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.fromMemberId").value(a.getId()))
                .andExpect(jsonPath("$.data.familyTreeId").value(first.getId()));
        for (String mode : new String[]{"BLOOD", "FAMILY"}) {
            query(owner, a, b, mode).andExpect(jsonPath("$.data.status").value("RESOLVED"))
                    .andExpect(jsonPath("$.data.mode").value("FAMILY"))
                    .andExpect(jsonPath("$.data.relations[0].type").value("PARTNERSHIP"));
        }
    }

    @Test
    void threeTreeCycleAndCompetingParentAreRejected() throws Exception {
        create(parent(a,b)).andExpect(status().isCreated());
        create(parent(b,c)).andExpect(status().isCreated());
        create(parent(c,a)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ANCESTRY_CYCLE"));
        create(parent(c,b)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PARENT_CONFLICT"));
    }

    @Test
    void oldTreeWriteAlsoChecksParentsOutsideItsTree() throws Exception {
        create(parent(a,b)).andExpect(status().isCreated());
        var another = newMember(second, "Another parent");
        send(owner, treeRoute(second), parent(another,b)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PARENT_CONFLICT"));
        send(owner, treeRoute(first), parent(a,c)).andExpect(status().isNotFound());
    }

    @Test
    void foreignClanAndUnsupportedCrossTreeTypeAreRejected() throws Exception {
        var foreign = newMember(newTree(newClan(owner)), "Foreign");
        create(parent(a,foreign)).andExpect(status().isNotFound());
        var data = parent(a,b);
        data.remove("parentRole");
        data.remove("parentageKind");
        data.put("relationshipType", "SIBLING_ASSERTION");
        create(data).andExpect(status().isBadRequest());
        send(reader, route(), parent(a,b)).andExpect(status().isForbidden());
        mvc.perform(get(route()).header("Authorization", bearer(newUser())))
                .andExpect(status().isNotFound());
    }

    @Test
    void oldTreeDetailAndPatchCannotAddressCrossTreeEdges() throws Exception {
        var data = new LinkedHashMap<String, Object>();
        data.put("fromMemberId", a.getId());
        data.put("toMemberId", b.getId());
        data.put("relationshipType", "PARENT_CHILD");
        data.put("parentageKind", "ADOPTIVE");
        data.put("parentRole", "FATHER");
        data.put("sourceNote", "Synthetic family source");
        data.put("visibility", "MEMBERS_ONLY");
        long id = created(data);
        mvc.perform(get(treeRoute(first) + "/" + id).header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());
        mvc.perform(patch(treeRoute(first) + "/" + id).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON).content("{\"expectedVersion\":0,\"status\":\"DISPUTED\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get(treeRoute(first)).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void patchRequiresVersionAndCanWithdrawThenReaccept() throws Exception {
        long id = created(parent(a,b));
        patchEdge(id, Map.of("expectedVersion", 0, "status", "DISPUTED"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.version").value(1));
        query(reader, a,b,"BLOOD").andExpect(jsonPath("$.data.status").value("UNDETERMINED"));
        patchEdge(id, Map.of("expectedVersion", 0, "status", "ACCEPTED")).andExpect(status().isConflict());
        patchEdge(id, Map.of("expectedVersion", 1, "status", "ACCEPTED")).andExpect(status().isOk());
        query(reader, a,b,"BLOOD").andExpect(jsonPath("$.data.status").value("RESOLVED"));
    }

    @Test
    void movingEndpointsRevalidatesScopeAndTouchesBothTrees() throws Exception {
        long id = created(parent(a,b));
        patchEdge(id, Map.of("expectedVersion",0,"fromMemberId",c.getId()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.familyTreeId").value(third.getId()));
        var foreign = newMember(newTree(newClan(owner)), "Foreign");
        patchEdge(id, Map.of("expectedVersion",1,"toMemberId",foreign.getId())).andExpect(status().isNotFound());
        assertThat(edges.findById(id).orElseThrow().getVersion()).isEqualTo(1);
    }

    @Test
    void hiddenEndpointIsNotListedOrTraversedByReader() throws Exception {
        long id = created(parent(a,b));
        create(parent(b,c)).andExpect(status().isCreated());
        b.setVisibility(GenealogyVisibility.RESTRICTED);
        b = members.saveAndFlush(b);
        mvc.perform(get(route()).header("Authorization",bearer(reader)))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(route()+"/"+id).header("Authorization",bearer(reader))).andExpect(status().isNotFound());
        query(reader,a,c,"BLOOD").andExpect(jsonPath("$.data.status").value("UNDETERMINED"))
                .andExpect(jsonPath("$.data.pathEdges.length()").value(0));
        query(owner,a,c,"BLOOD").andExpect(jsonPath("$.data.status").value("RESOLVED"));
    }

    @Test
    void dateEditChecksIncomingParentFromAnotherTree() throws Exception {
        a.setDateOfBirth(java.time.LocalDate.of(1980,1,1));
        a = members.saveAndFlush(a);
        created(parent(a,b));
        mvc.perform(patch("/api/v1/family-members/"+b.getId()).header("Authorization",bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("expectedVersion",b.getVersion(),"dateOfBirth","1970-01-01"))))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.errorCode").value("PARENT_DATE_CONFLICT"));
    }

    @Test
    void mergeRewiresIncomingCrossTreeEdge() throws Exception {
        long id = created(parent(a,b));
        var target = newMember(second,"Target");
        mvc.perform(post("/api/v1/family-trees/"+second.getId()+"/merge")
                        .header("Authorization",bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("sourceMemberId",b.getId(),"targetMemberId",target.getId(),
                                "expectedSourceVersion",b.getVersion(),"expectedTargetVersion",target.getVersion(),
                                "expectedTreeVersion",trees.findById(second.getId()).orElseThrow().getVersion()))))
                .andExpect(status().isOk());
        mvc.perform(get(route()+"/"+id).header("Authorization",bearer(owner)))
                .andExpect(jsonPath("$.data.toMemberId").value(target.getId()));
        query(owner,a,target,"BLOOD").andExpect(jsonPath("$.data.status").value("RESOLVED"));
    }

    String route() { return "/api/v1/clans/"+clan.getId()+"/relationships"; }
    String treeRoute(FamilyTree tree) { return "/api/v1/family-trees/"+tree.getId()+"/relationships"; }
    private final Map<Long, FamilyMember> spouseMap = new ConcurrentHashMap<>();

    FamilyMember getOrCreateSpouse(FamilyMember member) {
        return spouseMap.computeIfAbsent(member.getId(), id -> {
            var spouse = newMember(member.getFamilyTree(), "Spouse of " + member.getFullName());
            spouse.setVisibility(GenealogyVisibility.RESTRICTED);
            spouse = members.saveAndFlush(spouse);
            edges.saveAndFlush(FamilyRelationship.builder()
                    .familyTree(member.getFamilyTree())
                    .fromMember(member)
                    .toMember(spouse)
                    .relationshipType(RelationshipType.SPOUSE)
                    .partnershipState(PartnershipState.ACTIVE)
                    .episode("synthetic-fixture")
                    .status(RelationshipStatus.ACCEPTED)
                    .visibility(GenealogyVisibility.RESTRICTED)
                    .canonicalKey("spouse-" + member.getId() + "-" + spouse.getId())
                    .version(0L)
                    .sourceNote("test fixture spouse")
                    .build());
            return spouse;
        });
    }

    Map<String,Object> parent(FamilyMember from, FamilyMember to) {
        var spouse = getOrCreateSpouse(from);
        var data = new LinkedHashMap<String,Object>();
        data.put("fromMemberId",from.getId()); data.put("toMemberId",to.getId());
        data.put("otherParentId", spouse.getId());
        data.put("relationshipType","PARENT_CHILD"); data.put("parentageKind","BIOLOGICAL");
        data.put("parentRole","FATHER"); data.put("sourceNote","Synthetic family source");
        data.put("visibility","MEMBERS_ONLY");
        return data;
    }
    ResultActions send(User user,String path,Map<String,Object> data) throws Exception {
        return mvc.perform(post(path).header("Authorization",bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data)));
    }
    ResultActions create(Map<String,Object> data) throws Exception { return send(owner,route(),data); }
    long created(Map<String,Object> data) throws Exception {
        return json.readTree(create(data).andExpect(status().isCreated()).andReturn().getResponse().getContentAsString())
                .at("/data/id").longValue();
    }
    ResultActions patchEdge(long id,Map<String,Object> data) throws Exception {
        return mvc.perform(patch(route()+"/"+id).header("Authorization",bearer(owner))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(data)));
    }
    ResultActions query(User user,FamilyMember from,FamilyMember to,String mode) throws Exception {
        return mvc.perform(get("/api/v1/clans/"+clan.getId()+"/kinship").header("Authorization",bearer(user))
                        .param("settingsTreeId",first.getId().toString()).param("fromMemberId",from.getId().toString())
                        .param("toMemberId",to.getId().toString()).param("mode",mode))
                .andExpect(status().isOk());
    }
}
