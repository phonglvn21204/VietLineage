package com.company.project.module.clan.controller;

import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.invitation.entity.Invitation;
import com.company.project.module.invitation.enums.InvitationStatus;
import com.company.project.module.invitation.repository.InvitationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Former six vulnerability proofs are now blocked by a server-written owner_id. */
@SpringBootTest
@AutoConfigureMockMvc
class ClanPrivilegeEscalationAuditTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtTokenProvider tokens;
    @Autowired UserRepository users;
    @Autowired ClanRepository clans;
    @Autowired ClanMembershipRepository memberships;
    @Autowired ClanRoleRepository roles;
    @Autowired InvitationRepository invitations;

    private User user() {
        return users.saveAndFlush(User.builder().email("audit-fix-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused").fullName("Test User").emailVerified(true)
                .status(UserStatus.ACTIVE).build());
    }
    private String jwt(User u) { return "Bearer " + tokens.generateAccessToken(u.getId()); }
    private long create(User owner) throws Exception {
        MvcResult r = mvc.perform(post("/api/v1/clans").header("Authorization",jwt(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name","Secured Clan", "code", UUID.randomUUID().toString()))))
                .andExpect(status().isCreated()).andReturn();
        return json.readTree(r.getResponse().getContentAsString()).path("data").path("id").asLong();
    }

    @Test void strangerCannotUpdateClan() throws Exception {
        User owner=user(), stranger=user(); long id=create(owner);
        mvc.perform(put("/api/v1/clans/{id}",id).header("Authorization",jwt(stranger))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Intruder\"}"))
                .andExpect(status().isForbidden());
        assertThat(clans.findById(id).orElseThrow().getName()).isEqualTo("Secured Clan");
    }
    @Test void strangerCannotDeleteClan() throws Exception {
        User owner=user(), stranger=user(); long id=create(owner);
        mvc.perform(delete("/api/v1/clans/{id}",id).header("Authorization",jwt(stranger)))
                .andExpect(status().isForbidden());
        assertThat(clans.existsById(id)).isTrue();
    }
    @Test void outsiderCannotSelfJoin() throws Exception {
        User owner=user(), stranger=user(); long id=create(owner);
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(stranger))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", stranger.getId()))))
                .andExpect(status().isForbidden());
        assertThat(memberships.existsByUserIdAndClanId(stranger.getId(),id)).isFalse();
    }
    @Test void memberCannotAddAnotherMember() throws Exception {
        User owner=user(), member=user(), newcomer=user(); long id=create(owner);
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", member.getId()))))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(member))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", newcomer.getId()))))
                .andExpect(status().isForbidden());
        assertThat(memberships.existsByUserIdAndClanId(newcomer.getId(), id)).isFalse();
    }
    @Test void addMemberWithoutJwtIsUnauthorized() throws Exception {
        User owner=user(), newcomer=user(); long id=create(owner);
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", newcomer.getId()))))
                .andExpect(status().isUnauthorized());
        assertThat(memberships.existsByUserIdAndClanId(newcomer.getId(), id)).isFalse();
    }
    @Test void outsiderCannotCreateRoleOrAssignAdministratorRole() throws Exception {
        User owner=user(), stranger=user(); long id=create(owner);
        long administratorRoleId=roles.findByClanIdAndCode(id,ClanRoleType.CLAN_ADMINISTRATOR).orElseThrow().getId();
        mvc.perform(post("/api/v1/clans/{id}/roles",id).header("Authorization",jwt(stranger))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("clanId", id, "code", "CLAN_MANAGER", "name", "Clan Manager"))))
                .andExpect(status().isForbidden());
        mvc.perform(put("/api/v1/clans/{id}/members/{uid}/role",id,owner.getId())
                .header("Authorization",jwt(stranger)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roleId\":"+administratorRoleId+"}"))
                .andExpect(status().isForbidden());
        assertThat(roles.findByClanIdAndCode(id,ClanRoleType.CLAN_MANAGER)).isEmpty();
    }
    @Test void outsiderCannotForgeInvitation() throws Exception {
        User owner=user(), outsider=user(); long id=create(owner);
        long before=invitations.count();
        mvc.perform(post("/api/v1/invitations").header("Authorization",jwt(outsider))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("clanId",id,"inviterId",outsider.getId(),
                        "inviteeId",outsider.getId(),"inviteeEmail",outsider.getEmail()))))
                .andExpect(status().isForbidden());
        assertThat(invitations.count()).isEqualTo(before);
    }
    @Test void forgedLegacyRoleCannotBecomeOwner() throws Exception {
        User owner=user(), outsider=user(), newcomer=user(); long id=create(owner);
        Clan clan=clans.findById(id).orElseThrow();
        ClanRole administrator=roles.findByClanIdAndCode(id,ClanRoleType.CLAN_ADMINISTRATOR).orElseThrow();
        memberships.saveAndFlush(ClanMembership.builder().clan(clan).user(outsider)
                .role(administrator).status(MembershipStatus.ACTIVE).joinedAt(LocalDateTime.now()).build());
        mvc.perform(put("/api/v1/clans/{id}",id).header("Authorization",jwt(outsider))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Fake Administrator\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(outsider))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", newcomer.getId()))))
                .andExpect(status().isForbidden());
        assertThat(clans.findById(id).orElseThrow().getName()).isEqualTo("Secured Clan");
        assertThat(memberships.existsByUserIdAndClanId(newcomer.getId(), id)).isFalse();
    }
    @Test void legacyClanNullOwnerRejectsEvenAdministrator() throws Exception {
        User attacker=user(), newcomer=user();
        Clan legacy=clans.saveAndFlush(Clan.builder().name("Legacy")
                .code(UUID.randomUUID().toString()).build());
        ClanRole administrator=roles.saveAndFlush(ClanRole.builder().clan(legacy)
                .code(ClanRoleType.CLAN_ADMINISTRATOR).name("Clan Administrator").build());
        memberships.saveAndFlush(ClanMembership.builder().clan(legacy).user(attacker)
                .role(administrator).status(MembershipStatus.ACTIVE).joinedAt(LocalDateTime.now()).build());
        mvc.perform(put("/api/v1/clans/{id}",legacy.getId()).header("Authorization",jwt(attacker))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Hijacked\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/clans/{id}/members",legacy.getId())
                .header("Authorization",jwt(attacker))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", newcomer.getId()))))
                .andExpect(status().isForbidden());
        assertThat(clans.findById(legacy.getId()).orElseThrow().getOwner()).isNull();
        assertThat(memberships.existsByUserIdAndClanId(newcomer.getId(), legacy.getId())).isFalse();
    }
    @Test void realOwnerCanAddMemberAndAssignRole() throws Exception {
        User owner=user(), newcomer=user(); long id=create(owner);
        long memberRoleId=roles.findByClanIdAndCode(id,ClanRoleType.CLAN_MEMBER).orElseThrow().getId();
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", newcomer.getId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.userId").value(newcomer.getId()))
                .andExpect(jsonPath("$.data.clanId").value(id))
                .andExpect(jsonPath("$.data.roleId").value(memberRoleId))
                .andExpect(jsonPath("$.data.roleName").value("Clan Member"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.joinedAt").isNotEmpty());
        long administratorRoleId=roles.findByClanIdAndCode(id,ClanRoleType.CLAN_ADMINISTRATOR).orElseThrow().getId();
        mvc.perform(put("/api/v1/clans/{id}/members/{uid}/role",id,newcomer.getId())
                .header("Authorization",jwt(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roleId\":"+administratorRoleId+"}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CLAN_OWNER_ROLE_RESERVED"));
        assertThat(memberships.findByUserIdAndClanId(newcomer.getId(),id).orElseThrow()
                .getRole().getId()).isEqualTo(memberRoleId);
        mvc.perform(put("/api/v1/clans/{id}/members/{uid}/role",id,owner.getId())
                .header("Authorization",jwt(owner)).contentType(MediaType.APPLICATION_JSON)
                .content("{\"roleId\":"+memberRoleId+"}"))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", user().getId(), "roleId", administratorRoleId))))
                .andExpect(status().isConflict());
        mvc.perform(post("/api/v1/clans/{id}/roles", id)
                .header("Authorization", jwt(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("clanId", id, "code", "CLAN_ADMINISTRATOR"))))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("CLAN_OWNER_ROLE_RESERVED"));
    }
    @Test void ownerCanAddMemberWithExplicitRole() throws Exception {
        User owner=user(), newcomer=user(); long id=create(owner);
        ClanRole manager=roles.saveAndFlush(ClanRole.builder()
                .clan(clans.findById(id).orElseThrow())
                .code(ClanRoleType.CLAN_MANAGER).name("Clan Manager").build());
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", newcomer.getId(), "roleId", manager.getId()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.roleId").value(manager.getId()))
                .andExpect(jsonPath("$.data.roleName").value("Clan Manager"));
        assertThat(memberships.findByUserIdAndClanId(newcomer.getId(), id).orElseThrow()
                .getRole().getId()).isEqualTo(manager.getId());
    }
    @Test void addMemberWithoutUserIdFailsValidation() throws Exception {
        User owner=user(); long id=create(owner);
        long before=memberships.count();
        mvc.perform(post("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content("{}"))
                .andExpect(status().isBadRequest());
        assertThat(memberships.count()).isEqualTo(before);
    }
    @Test void ownerCannotImpersonateInviterAndInviteeCannotBeGuessedByCode() throws Exception {
        User owner=user(), other=user(), invited=user(); long id=create(owner);
        mvc.perform(post("/api/v1/invitations").header("Authorization",jwt(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("clanId",id,"inviterId",other.getId(),
                        "inviteeEmail",invited.getEmail(),"inviteeId",invited.getId()))))
                .andExpect(status().isForbidden());
        MvcResult response = mvc.perform(post("/api/v1/invitations")
                .header("Authorization",jwt(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("clanId",id,"inviterId",owner.getId(),
                        "inviteeEmail",invited.getEmail(),"inviteeId",invited.getId()))))
                .andExpect(status().isCreated()).andReturn();
        String code=json.readTree(response.getResponse().getContentAsString()).path("data").path("inviteCode").asText();
        mvc.perform(post("/api/v1/invitations/code/{code}/accept",code)
                .header("Authorization",jwt(other))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/invitations/code/{code}",code)
                .header("Authorization",jwt(other))).andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/invitations/code/{code}/accept",code)
                .header("Authorization",jwt(invited))).andExpect(status().isOk());
        assertThat(memberships.existsByUserIdAndClanId(invited.getId(),id)).isTrue();
    }
    @Test void ownerOfOneClanCannotManageAnotherClan() throws Exception {
        User ownerA=user(), ownerB=user();
        long a=create(ownerA), b=create(ownerB);
        mvc.perform(put("/api/v1/clans/{id}",b).header("Authorization",jwt(ownerA))
                .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Stolen\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v1/clans/{id}/members",b)
                .header("Authorization",jwt(ownerA))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("userId", ownerA.getId()))))
                .andExpect(status().isForbidden());
        assertThat(clans.findById(a).orElseThrow().getOwner().getId()).isEqualTo(ownerA.getId());
        assertThat(clans.findById(b).orElseThrow().getOwner().getId()).isEqualTo(ownerB.getId());
    }
    @Test void historicalInvitationCannotSelfEnrollEvenIfInviterWasOwner() throws Exception {
        User owner=user(), outsider=user(); long id=create(owner);
        Invitation old=invitations.saveAndFlush(Invitation.builder()
                .clan(clans.findById(id).orElseThrow()).inviter(owner).invitee(outsider)
                .inviteeEmail(outsider.getEmail()).inviteCode(UUID.randomUUID().toString().substring(0,12))
                .trustedIssuance(false).status(InvitationStatus.PENDING)
                .expiredAt(LocalDateTime.now().plusDays(3)).build());
        mvc.perform(post("/api/v1/invitations/code/{code}/accept",old.getInviteCode())
                .header("Authorization",jwt(outsider))).andExpect(status().isForbidden());
        assertThat(memberships.existsByUserIdAndClanId(outsider.getId(),id)).isFalse();
    }
    @Test void strangerCannotReadInvitationOrMemberRoster() throws Exception {
        User owner=user(), stranger=user(), invitee=user(); long id=create(owner);
        MvcResult r=mvc.perform(post("/api/v1/invitations").header("Authorization",jwt(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("clanId",id,"inviterId",owner.getId(),
                        "inviteeEmail",invitee.getEmail(),"inviteeId",invitee.getId()))))
                .andExpect(status().isCreated()).andReturn();
        JsonNode data=json.readTree(r.getResponse().getContentAsString()).path("data");
        mvc.perform(get("/api/v1/invitations/{id}",data.path("id").asLong())
                .header("Authorization",jwt(stranger))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/invitations").param("clanId",Long.toString(id))
                .header("Authorization",jwt(stranger))).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/clans/{id}/members",id)
                .header("Authorization",jwt(stranger))).andExpect(status().isForbidden());
    }

}

