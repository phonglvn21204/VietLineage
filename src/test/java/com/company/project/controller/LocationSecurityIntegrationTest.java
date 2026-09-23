package com.company.project.controller;

import com.company.project.config.JwtTokenProvider;
import com.company.project.entity.Clan;
import com.company.project.entity.ClanMembership;
import com.company.project.entity.ClanRole;
import com.company.project.entity.Location;
import com.company.project.entity.User;
import com.company.project.entity.enums.AncestralLocationType;
import com.company.project.entity.enums.ClanRoleType;
import com.company.project.entity.enums.LocationVisibility;
import com.company.project.entity.enums.MembershipStatus;
import com.company.project.entity.enums.UserStatus;
import com.company.project.repository.ClanMembershipRepository;
import com.company.project.repository.ClanRepository;
import com.company.project.repository.ClanRoleRepository;
import com.company.project.repository.LocationRepository;
import com.company.project.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Task 12B temporary safe policy: PUBLIC-only GETs while Clan membership and
 * roles can be self-granted; writes are fail-closed and never persist.
 */
@SpringBootTest
@AutoConfigureMockMvc
class LocationSecurityIntegrationTest {

    @Autowired private MockMvc mvc;
    @Autowired private JwtTokenProvider tokens;
    @Autowired private UserRepository users;
    @Autowired private ClanRepository clans;
    @Autowired private ClanRoleRepository roles;
    @Autowired private ClanMembershipRepository memberships;
    @Autowired private LocationRepository locations;

    private User stranger;
    private User member;
    private User leader;
    private User banned;
    private Clan clanA;
    private Clan clanB;
    private Location publicOne;
    private Location membersOnlyOne;
    private Location privateOne;
    private Location otherClanPublic;

    @BeforeEach
    void setup() {
        stranger = newUser();
        member = newUser();
        leader = newUser();
        banned = newUser();
        clanA = clans.saveAndFlush(Clan.builder()
                .name("Location Sec Clan").code("LOCSEC-" + UUID.randomUUID().toString().substring(0, 8)).build());
        clanB = clans.saveAndFlush(Clan.builder()
                .name("Other Clan").code("LOCOTHER-" + UUID.randomUUID().toString().substring(0, 8)).build());

        ClanRole leaderRole = roles.saveAndFlush(ClanRole.builder()
                .clan(clanA).code(ClanRoleType.LEADER).name("Leader").build());
        membership(member, clanA, null, MembershipStatus.ACTIVE);
        membership(leader, clanA, leaderRole, MembershipStatus.ACTIVE);
        membership(banned, clanA, null, MembershipStatus.BANNED);

        publicOne = location(clanA, "Cong lang", AncestralLocationType.HISTORICAL_SITE, LocationVisibility.PUBLIC);
        location(clanA, "Cong lang phu", AncestralLocationType.CEMETERY, LocationVisibility.PUBLIC);
        membersOnlyOne = location(clanA, "Nha tho to", AncestralLocationType.ANCESTRAL_HOUSE, LocationVisibility.MEMBERS_ONLY);
        location(clanA, "Nha tho chi", AncestralLocationType.ANCESTRAL_HOUSE, LocationVisibility.MEMBERS_ONLY);
        privateOne = location(clanA, "Mo to bi mat", AncestralLocationType.CEMETERY, LocationVisibility.PRIVATE);
        location(clanA, "Tu duong rieng", AncestralLocationType.CLAN_TEMPLE, LocationVisibility.PRIVATE);
        otherClanPublic = location(clanB, "Cong lang B", AncestralLocationType.HISTORICAL_SITE, LocationVisibility.PUBLIC);
    }

    private User newUser() {
        return users.saveAndFlush(User.builder()
                .email("locsec-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused-password-hash")
                .fullName("Loc Sec User")
                .emailVerified(true)
                .phoneVerified(false)
                .status(UserStatus.ACTIVE)
                .build());
    }

    private void membership(User user, Clan clan, ClanRole role, MembershipStatus status) {
        memberships.saveAndFlush(ClanMembership.builder()
                .user(user).clan(clan).role(role)
                .status(status).joinedAt(LocalDateTime.now()).build());
    }

    private Location location(Clan clan, String name, AncestralLocationType type, LocationVisibility visibility) {
        return locations.saveAndFlush(Location.builder()
                .clan(clan).name(name).locationType(type).visibility(visibility)
                .province("Hue").latitude(16.4637).longitude(107.5909).build());
    }

    private String bearer(User user) {
        return "Bearer " + tokens.generateAccessToken(user.getId());
    }

    private String validCreateBody() {
        return "{\"name\":\"Nha tho moi\",\"locationType\":\"ANCESTRAL_HOUSE\","
                + "\"visibility\":\"MEMBERS_ONLY\",\"province\":\"Hue\","
                + "\"latitude\":16.4637,\"longitude\":107.5909}";
    }

    @Test
    void writesWithoutToken_return401() throws Exception {
        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .contentType(MediaType.APPLICATION_JSON).content(validCreateBody()))
                .andExpect(status().isUnauthorized());
        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"X\"}"))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId()))
                .andExpect(status().isUnauthorized());
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void postWithRefreshToken_returns401() throws Exception {
        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", "Bearer " + tokens.generateRefreshToken(leader.getId()))
                        .contentType(MediaType.APPLICATION_JSON).content(validCreateBody()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void postPatchDeleteAuthenticated_return403AndPersistNothing() throws Exception {
        long countBefore = locations.countByClanId(clanA.getId());
        String nameBefore = publicOne.getName();

        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON).content(validCreateBody()))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mutated Name\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isForbidden());

        assertThat(locations.countByClanId(clanA.getId())).isEqualTo(countBefore);
        assertThat(locations.findById(publicOne.getId()).orElseThrow().getName()).isEqualTo(nameBefore);
    }

    @Test
    void invalidWritePayloads_return400BeforeFailClosedGate() throws Exception {
        String token = bearer(member);
        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"  \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ok Name\",\"latitude\":16.4}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Ok Name\",\"clanId\":999}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"phone\":\"0912345678\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listPublicOnlyUntilClanAuthorizationIsSecured() throws Exception {
        // Stranger: PUBLIC only (2 of 6), totalElements hides the rest.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(stranger)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content.length()").value(2))
                .andExpect(jsonPath("$.data.content[?(@.visibility != 'PUBLIC')]").doesNotExist());

        // Banned: same as stranger.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(banned)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));

        // ACTIVE member is not trusted yet: self-join is unauthenticated at clan level.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content[?(@.visibility != 'PUBLIC')]").doesNotExist());

        // LEADER claims are not trusted yet.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));
    }

    @Test
    void listPagingAndTypeFilter_areExact() throws Exception {
        // size=1 over 2 PUBLIC rows: totals stay 2, content is 1.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(member))
                        .param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.totalPages").value(2))
                .andExpect(jsonPath("$.data.content.length()").value(1));

        // Type filter counts only visible rows of that type.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(member))
                        .param("type", "ANCESTRAL_HOUSE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0))
                .andExpect(jsonPath("$.data.content.length()").value(0));
    }

    @Test
    void listInvalidInputs_return400() throws Exception {
        String token = bearer(member);
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", token).param("type", "CASTLE"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", token).param("size", "0"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", token).param("size", "101"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", token).param("page", "-1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/clans/{id}/locations", 999999L)
                        .header("Authorization", token))
                .andExpect(status().isNotFound());
    }

    @Test
    void detailVisibility_neverLeaks() throws Exception {
        // PUBLIC visible to stranger, without entity graph.
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", bearer(stranger)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(publicOne.getId()))
                .andExpect(jsonPath("$.data.clanId").value(clanA.getId()))
                .andExpect(jsonPath("$.data.events").doesNotExist())
                .andExpect(jsonPath("$.data.clan").doesNotExist());

        // PRIVATE hidden from stranger and plain member.
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), privateOne.getId())
                        .header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), privateOne.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isNotFound());

        // Neither manager claims nor memberships are currently trustworthy.
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), privateOne.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), membersOnlyOne.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isNotFound());

        // Cross-clan id under the wrong clan path: 404, no leak.
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), otherClanPublic.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void selfPromotedLeaderCannotReadMembersOnlyOrPrivateLocations() throws Exception {
        // Former self-grant exploit must now be blocked even for legacy clans.
        String attacker = bearer(stranger);
        mvc.perform(post("/api/v1/clans/{id}/members/{userId}", clanA.getId(), stranger.getId())
                        .header("Authorization", attacker))
                .andExpect(status().isForbidden());
        Long leaderRoleId = roles.findByClanIdAndCode(clanA.getId(), ClanRoleType.LEADER)
                .orElseThrow().getId();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/v1/clans/{id}/members/{userId}/role", clanA.getId(), stranger.getId())
                        .header("Authorization", attacker)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleId\":" + leaderRoleId + "}"))
                .andExpect(status().isForbidden());

        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", attacker))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), membersOnlyOne.getId())
                        .header("Authorization", attacker))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), privateOne.getId())
                        .header("Authorization", attacker))
                .andExpect(status().isNotFound());
    }
}
