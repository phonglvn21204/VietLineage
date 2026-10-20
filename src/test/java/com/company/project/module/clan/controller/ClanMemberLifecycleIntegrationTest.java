package com.company.project.module.clan.controller;

import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ClanMemberLifecycleIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired JwtTokenProvider tokens;
    @Autowired UserRepository users;
    @Autowired ClanRepository clans;
    @Autowired ClanRoleRepository roles;
    @Autowired ClanMembershipRepository memberships;
    @Autowired JdbcTemplate jdbc;

    private User user() {
        return users.saveAndFlush(User.builder()
                .email("clan-lifecycle-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused").emailVerified(true).status(UserStatus.ACTIVE).build());
    }

    private Clan clan(User owner) throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/clans")
                        .header("Authorization", jwt(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "name", "Lifecycle Test Clan", "code", UUID.randomUUID().toString()))))
                .andExpect(status().isCreated()).andReturn();
        long clanId = json.readTree(result.getResponse().getContentAsString())
                .path("data").path("id").asLong();
        return clans.findById(clanId).orElseThrow();
    }

    private String jwt(User user) {
        return "Bearer " + tokens.generateAccessToken(user.getId());
    }

    private MvcResult add(User owner, Long clanId, Long userId) throws Exception {
        return mvc.perform(post("/api/v1/clans/{id}/members", clanId)
                        .header("Authorization", jwt(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("userId", userId))))
                .andReturn();
    }

    private long membershipCount(Long clanId, Long userId) {
        return jdbc.queryForObject("SELECT COUNT(*) FROM clan_memberships WHERE clan_id = ? AND user_id = ?",
                Long.class, clanId, userId);
    }

    @Test void ownerAddsMemberOnceWithDefaultRole() throws Exception {
        User owner = user(), target = user();
        Clan clan = clan(owner);
        Long memberRoleId = roles.findByClanIdAndCode(clan.getId(), ClanRoleType.CLAN_MEMBER)
                .orElseThrow().getId();

        MvcResult result = add(owner, clan.getId(), target.getId());

        assertThat(result.getResponse().getStatus()).isEqualTo(201);
        assertThat(json.readTree(result.getResponse().getContentAsString()).path("data")
                .path("roleId").asLong()).isEqualTo(memberRoleId);
        ClanMembership saved = memberships.findByUserIdAndClanId(target.getId(), clan.getId()).orElseThrow();
        assertThat(saved.getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        assertThat(saved.getRole().getId()).isEqualTo(memberRoleId);
        assertThat(saved.getJoinedAt()).isNotNull();
        assertThat(membershipCount(clan.getId(), target.getId())).isEqualTo(1);
    }

    @Test void secondAddReturnsConflictAndKeepsOneMembership() throws Exception {
        User owner = user(), target = user();
        Clan clan = clan(owner);
        assertThat(add(owner, clan.getId(), target.getId()).getResponse().getStatus()).isEqualTo(201);
        Long membershipId = memberships.findByUserIdAndClanId(target.getId(), clan.getId())
                .orElseThrow().getId();

        MvcResult second = add(owner, clan.getId(), target.getId());

        assertThat(second.getResponse().getStatus()).isEqualTo(409);
        assertThat(json.readTree(second.getResponse().getContentAsString())
                .path("message").asText()).isEqualTo("User is already an active clan member");
        assertThat(membershipCount(clan.getId(), target.getId())).isEqualTo(1);
        assertThat(memberships.findByUserIdAndClanId(target.getId(), clan.getId())
                .orElseThrow().getId()).isEqualTo(membershipId);
    }

    @Test void pendingMembershipIsNotReactivated() throws Exception {
        assertExistingStatusUnchanged(MembershipStatus.PENDING, "Clan membership is pending");
    }

    @Test void bannedMembershipIsNotReactivated() throws Exception {
        assertExistingStatusUnchanged(MembershipStatus.BANNED, "Clan membership is banned");
    }

    @Test void removedMembershipIsNotReactivated() throws Exception {
        assertExistingStatusUnchanged(MembershipStatus.REMOVED, "Clan membership was removed");
    }

    @Test void inactiveMembershipIsNotReactivated() throws Exception {
        assertExistingStatusUnchanged(MembershipStatus.INACTIVE, "Clan membership is inactive");
    }

    private void assertExistingStatusUnchanged(MembershipStatus status, String message) throws Exception {
        User owner = user(), target = user();
        Clan clan = clan(owner);
        LocalDateTime joinedAt = LocalDateTime.of(2026, 1, 1, 12, 0);
        Long membershipId = memberships.saveAndFlush(ClanMembership.builder()
                .clan(clan).user(target).status(status).joinedAt(joinedAt).build()).getId();

        MvcResult result = add(owner, clan.getId(), target.getId());

        assertThat(result.getResponse().getStatus()).isEqualTo(409);
        assertThat(json.readTree(result.getResponse().getContentAsString())
                .path("message").asText()).isEqualTo(message);
        ClanMembership unchanged = memberships.findByUserIdAndClanId(target.getId(), clan.getId())
                .orElseThrow();
        assertThat(unchanged.getId()).isEqualTo(membershipId);
        assertThat(unchanged.getStatus()).isEqualTo(status);
        assertThat(unchanged.getRole()).isNull();
        assertThat(unchanged.getJoinedAt()).isEqualTo(joinedAt);
        assertThat(membershipCount(clan.getId(), target.getId())).isEqualTo(1);
    }

    @Test void concurrentAddsYieldOneCreatedOneConflict() throws Exception {
        User owner = user(), target = user();
        Clan clan = clan(owner);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<MvcResult> first = pool.submit(() -> {
                start.await();
                return add(owner, clan.getId(), target.getId());
            });
            Future<MvcResult> second = pool.submit(() -> {
                start.await();
                return add(owner, clan.getId(), target.getId());
            });
            start.countDown();

            MvcResult firstResult = first.get(30, TimeUnit.SECONDS);
            MvcResult secondResult = second.get(30, TimeUnit.SECONDS);
            assertThat(new int[]{firstResult.getResponse().getStatus(), secondResult.getResponse().getStatus()})
                    .containsExactlyInAnyOrder(201, 409);
            MvcResult conflict = firstResult.getResponse().getStatus() == 409 ? firstResult : secondResult;
            assertThat(json.readTree(conflict.getResponse().getContentAsString())
                    .path("message").asText()).isEqualTo("User is already an active clan member");
            assertThat(membershipCount(clan.getId(), target.getId())).isEqualTo(1);
            assertThat(memberships.findByUserIdAndClanId(target.getId(), clan.getId())
                    .orElseThrow().getStatus()).isEqualTo(MembershipStatus.ACTIVE);
        } finally {
            pool.shutdownNow();
        }
    }
}

