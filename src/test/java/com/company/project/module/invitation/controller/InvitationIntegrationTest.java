package com.company.project.module.invitation.controller;

import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.invitation.enums.InvitationStatus;
import com.company.project.module.invitation.repository.InvitationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
@ExtendWith(OutputCaptureExtension.class)
class InvitationIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtTokenProvider tokens;
    @Autowired UserRepository users;
    @Autowired InvitationRepository invitations;
    @Autowired ClanMembershipRepository memberships;
    @Autowired ClanRoleRepository roles;
    @Autowired JdbcTemplate jdbc;

    @Test
    void personalInboxShowsOnlyAddressedInvitationsAndAcceptAssignsMemberRole() throws Exception {
        User owner = user(), recipient = user(), stranger = user();
        long clanId = clan(owner);
        JsonNode mine = invite(owner, clanId, recipient.getEmail().toUpperCase(), null);
        invite(owner, clanId, stranger.getEmail(), stranger.getId());

        MvcResult inbox = mvc.perform(get("/api/v1/invitations/me?status=PENDING")
                .header("Authorization", jwt(recipient))).andReturn();
        assertThat(inbox.getResponse().getStatus()).isEqualTo(200);
        JsonNode content = body(inbox).at("/data/content");
        assertThat(content.size()).isEqualTo(1);
        assertThat(content.get(0).path("id").asLong()).isEqualTo(mine.path("id").asLong());
        assertThat(body(mvc.perform(get("/api/v1/invitations/me")
                .header("Authorization", jwt(stranger))).andReturn()).at("/data/totalElements").asLong()).isEqualTo(1);
        assertThat(mvc.perform(get("/api/v1/invitations?clanId=" + clanId)
                .header("Authorization", jwt(recipient))).andReturn().getResponse().getStatus()).isEqualTo(403);

        String code = mine.path("inviteCode").asText();
        assertThat(mvc.perform(post("/api/v1/invitations/code/{code}/accept", code)
                .header("Authorization", jwt(stranger))).andReturn().getResponse().getStatus()).isEqualTo(403);
        assertThat(mvc.perform(post("/api/v1/invitations/code/{code}/accept", code)
                .header("Authorization", jwt(recipient))).andReturn().getResponse().getStatus()).isEqualTo(200);
        var membership = memberships.findByUserIdAndClanId(recipient.getId(), clanId).orElseThrow();
        assertThat(membership.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(membership.getRole().getId()).isEqualTo(roles.findByClanIdAndCode(clanId,
                ClanRoleType.CLAN_MEMBER).orElseThrow().getId());
    }

    @Test
    void expiredInvitationPersistsExpiredStatusWithoutBindingRecipient(CapturedOutput output) throws Exception {
        User owner = user(), recipient = user();
        long clanId = clan(owner);
        JsonNode invitation = invite(owner, clanId, recipient.getEmail(), null);
        long id = invitation.path("id").asLong();
        jdbc.update("update invitations set expired_at=? where id=?",
                Timestamp.valueOf(LocalDateTime.now().minusDays(1)), id);

        MvcResult rejected = mvc.perform(post("/api/v1/invitations/code/{code}/accept",
                        invitation.path("inviteCode").asText())
                .header("Authorization", jwt(recipient))).andReturn();
        assertThat(rejected.getResponse().getStatus()).isEqualTo(400);
        assertThat(rejected.getResponse().getContentAsString()).doesNotContain(invitation.path("inviteCode").asText());
        assertThat(output.getAll()).doesNotContain(invitation.path("inviteCode").asText());
        var saved = invitations.findById(id).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(InvitationStatus.EXPIRED);
        assertThat(saved.getInvitee()).isNull();
        assertThat(memberships.existsByUserIdAndClanId(recipient.getId(), clanId)).isFalse();
    }

    private User user() {
        return users.saveAndFlush(User.builder().email("invitation-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused").emailVerified(true).status(UserStatus.ACTIVE).build());
    }

    private long clan(User owner) throws Exception {
        MvcResult response = mvc.perform(post("/api/v1/clans")
                .header("Authorization", jwt(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("name", "Invitation test clan",
                        "code", UUID.randomUUID().toString())))).andReturn();
        assertThat(response.getResponse().getStatus()).isEqualTo(201);
        return body(response).at("/data/id").asLong();
    }

    private JsonNode invite(User owner, long clanId, String email, Long inviteeId) throws Exception {
        var payload = new HashMap<String, Object>();
        payload.put("clanId", clanId);
        payload.put("inviterId", owner.getId());
        payload.put("inviteeEmail", email);
        if (inviteeId != null) {
            payload.put("inviteeId", inviteeId);
        }
        MvcResult response = mvc.perform(post("/api/v1/invitations")
                .header("Authorization", jwt(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(payload))).andReturn();
        assertThat(response.getResponse().getStatus()).isEqualTo(201);
        return body(response).path("data");
    }

    private String jwt(User user) {
        return "Bearer " + tokens.generateAccessToken(user.getId());
    }

    private JsonNode body(MvcResult result) throws Exception {
        return json.readTree(result.getResponse().getContentAsString());
    }
}
