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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ClanMemberCandidateIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtTokenProvider tokens;
    @Autowired UserRepository users;
    @Autowired ClanRepository clans;
    @Autowired ClanRoleRepository roles;
    @Autowired ClanMembershipRepository memberships;

    private User user(String label) {
        return users.saveAndFlush(User.builder()
                .email(label + "-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused").fullName(label)
                .phone("unverified-private-phone")
                .avatarUrl("https://example.com/avatar.png")
                .emailVerified(true).status(UserStatus.ACTIVE).build());
    }

    private String jwt(User user) {
        return "Bearer " + tokens.generateAccessToken(user.getId());
    }

    private Clan clan(User owner) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/clans")
                        .header("Authorization", jwt(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "name", "Candidate Test Clan", "code", UUID.randomUUID().toString()))))
                .andExpect(status().isCreated()).andReturn();
        long id = json.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asLong();
        return clans.findById(id).orElseThrow();
    }

    private MvcResult lookup(Clan clan, User caller, String email) throws Exception {
        return mvc.perform(get("/api/v1/clans/{id}/member-candidates", clan.getId())
                        .header("Authorization", jwt(caller))
                        .param("email", email))
                .andReturn();
    }

    private JsonNode data(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString()).path("data");
    }

    private ClanMembership membership(Clan clan, User target, MembershipStatus status, ClanRole role) {
        return memberships.saveAndFlush(ClanMembership.builder()
                .clan(clan).user(target).status(status).role(role)
                .joinedAt(LocalDateTime.of(2026, 1, 1, 12, 0)).build());
    }

    @Test void ownerFindsExactUserWithMinimalResponse() throws Exception {
        User owner = user("owner"), target = user("target");
        Clan clan = clan(owner);

        MvcResult result = lookup(clan, owner, "  " + target.getEmail().toUpperCase() + "  ");

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode candidate = data(result);
        assertThat(candidate.size()).isEqualTo(8);
        assertThat(candidate.path("userId").asLong()).isEqualTo(target.getId());
        assertThat(candidate.path("fullName").asText()).isEqualTo(target.getFullName());
        assertThat(candidate.path("email").asText()).isEqualTo(target.getEmail());
        assertThat(candidate.path("avatarUrl").asText()).isEqualTo(target.getAvatarUrl());
        assertThat(candidate.path("alreadyMember").asBoolean()).isFalse();
        assertThat(candidate.path("membershipStatus").isNull()).isTrue();
        assertThat(candidate.path("roleId").isNull()).isTrue();
        assertThat(candidate.path("roleName").isNull()).isTrue();
        assertThat(result.getResponse().getContentAsString())
                .doesNotContain(target.getPhone(), "passwordHash", "googleSubject", "userStatus");
    }

    @Test void noJwtIsUnauthorized() throws Exception {
        User owner = user("owner"), target = user("target");
        Clan clan = clan(owner);

        MvcResult result = mvc.perform(get("/api/v1/clans/{id}/member-candidates", clan.getId())
                        .param("email", target.getEmail()))
                .andExpect(status().isUnauthorized()).andReturn();

        assertThat(result.getResponse().getContentAsString()).doesNotContain(target.getEmail());
    }

    @Test void outsiderCannotProbeCandidateEvenWithMalformedEmail() throws Exception {
        User owner = user("owner"), outsider = user("outsider"), target = user("target");
        Clan clan = clan(owner);

        for (String email : new String[]{target.getEmail(), "invalid"}) {
            MvcResult result = lookup(clan, outsider, email);
            assertThat(result.getResponse().getStatus()).isEqualTo(403);
            assertThat(result.getResponse().getContentAsString())
                    .doesNotContain(target.getEmail(), target.getFullName(), target.getPhone());
        }
    }

    @Test void ordinaryMemberCannotProbeCandidate() throws Exception {
        User owner = user("owner"), member = user("member"), target = user("target");
        Clan clan = clan(owner);
        ClanRole memberRole = roles.findByClanIdAndCode(clan.getId(), ClanRoleType.CLAN_MEMBER).orElseThrow();
        membership(clan, member, MembershipStatus.ACTIVE, memberRole);

        MvcResult result = lookup(clan, member, target.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(target.getEmail());
    }

    @Test void forgedAdministratorCannotProbeCandidate() throws Exception {
        User owner = user("owner"), forged = user("forged"), target = user("target");
        Clan clan = clan(owner);
        ClanRole administrator = roles.findByClanIdAndCode(clan.getId(), ClanRoleType.CLAN_ADMINISTRATOR).orElseThrow();
        membership(clan, forged, MembershipStatus.ACTIVE, administrator);

        MvcResult result = lookup(clan, forged, target.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(target.getEmail());
    }

    @Test void legacyClanWithoutOwnerFailsClosed() throws Exception {
        User caller = user("caller"), target = user("target");
        Clan legacy = clans.saveAndFlush(Clan.builder()
                .name("Legacy Candidate Clan").code(UUID.randomUUID().toString()).build());

        MvcResult result = lookup(legacy, caller, target.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(403);
        assertThat(result.getResponse().getContentAsString()).doesNotContain(target.getEmail());
    }

    @Test void unknownEmailReturnsNotFoundWithoutEchoingQuery() throws Exception {
        User owner = user("owner");
        Clan clan = clan(owner);
        String missing = "missing-" + UUID.randomUUID() + "@example.com";

        MvcResult result = lookup(clan, owner, missing);

        assertThat(result.getResponse().getStatus()).isEqualTo(404);
        assertThat(json.readTree(result.getResponse().getContentAsString())
                .path("message").asText()).isEqualTo("Member candidate not found");
        assertThat(result.getResponse().getContentAsString()).doesNotContain(missing);
    }

    @Test void invalidEmailReturnsBadRequest() throws Exception {
        User owner = user("owner");
        Clan clan = clan(owner);
        for (String invalid : new String[]{"", " ", "abc", "x".repeat(250) + "@example.com"}) {
            MvcResult result = lookup(clan, owner, invalid);
            assertThat(result.getResponse().getStatus()).isEqualTo(400);
        }
        MvcResult missing = mvc.perform(get("/api/v1/clans/{id}/member-candidates", clan.getId())
                        .header("Authorization", jwt(owner)))
                .andReturn();
        assertThat(missing.getResponse().getStatus()).isEqualTo(400);
    }

    @Test void activeCandidateIncludesClanRole() throws Exception {
        User owner = user("owner"), target = user("target");
        Clan clan = clan(owner);
        ClanRole memberRole = roles.findByClanIdAndCode(clan.getId(), ClanRoleType.CLAN_MEMBER).orElseThrow();
        membership(clan, target, MembershipStatus.ACTIVE, memberRole);

        MvcResult result = lookup(clan, owner, target.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode candidate = data(result);
        assertThat(candidate.path("alreadyMember").asBoolean()).isTrue();
        assertThat(candidate.path("membershipStatus").asText()).isEqualTo("ACTIVE");
        assertThat(candidate.path("roleId").asLong()).isEqualTo(memberRole.getId());
        assertThat(candidate.path("roleName").asText()).isEqualTo("Clan Member");
    }

    @Test void bannedCandidateIsReadOnlyAndAllowsNullRole() throws Exception {
        assertStatusIsReadOnly(MembershipStatus.BANNED);
    }

    @Test void pendingCandidateIsReadOnly() throws Exception {
        assertStatusIsReadOnly(MembershipStatus.PENDING);
    }

    @Test void removedCandidateIsReadOnly() throws Exception {
        assertStatusIsReadOnly(MembershipStatus.REMOVED);
    }

    @Test void inactiveCandidateIsReadOnly() throws Exception {
        assertStatusIsReadOnly(MembershipStatus.INACTIVE);
    }

    private void assertStatusIsReadOnly(MembershipStatus status) throws Exception {
        User owner = user("owner"), target = user("target");
        Clan clan = clan(owner);
        ClanMembership existing = membership(clan, target, status, null);
        Long membershipId = existing.getId();
        LocalDateTime joinedAt = existing.getJoinedAt();

        MvcResult result = lookup(clan, owner, target.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode candidate = data(result);
        assertThat(candidate.path("alreadyMember").asBoolean()).isTrue();
        assertThat(candidate.path("membershipStatus").asText()).isEqualTo(status.name());
        assertThat(candidate.path("roleId").isNull()).isTrue();
        assertThat(candidate.path("roleName").isNull()).isTrue();
        ClanMembership unchanged = memberships.findByUserIdAndClanId(target.getId(), clan.getId()).orElseThrow();
        assertThat(unchanged.getId()).isEqualTo(membershipId);
        assertThat(unchanged.getStatus()).isEqualTo(status);
        assertThat(unchanged.getRole()).isNull();
        assertThat(unchanged.getJoinedAt()).isEqualTo(joinedAt);
    }

    @Test void membershipInAnotherClanDoesNotLeak() throws Exception {
        User ownerA = user("owner-a"), ownerB = user("owner-b"), target = user("target");
        Clan clanA = clan(ownerA), clanB = clan(ownerB);
        ClanRole roleA = roles.findByClanIdAndCode(clanA.getId(), ClanRoleType.CLAN_MEMBER).orElseThrow();
        membership(clanA, target, MembershipStatus.ACTIVE, roleA);

        MvcResult result = lookup(clanB, ownerB, target.getEmail());

        assertThat(result.getResponse().getStatus()).isEqualTo(200);
        JsonNode candidate = data(result);
        assertThat(candidate.path("alreadyMember").asBoolean()).isFalse();
        assertThat(candidate.path("membershipStatus").isNull()).isTrue();
        assertThat(candidate.path("roleId").isNull()).isTrue();
        assertThat(candidate.path("roleName").isNull()).isTrue();
        assertThat(result.getResponse().getContentAsString()).doesNotContain(clanA.getCode());
    }
}

