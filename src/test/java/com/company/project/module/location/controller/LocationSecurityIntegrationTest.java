package com.company.project.module.location.controller;

import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.AncestralLocationType;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.location.repository.LocationRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.time.LocalDateTime;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Task 12B.2: owner-only writes + SQL-scoped visibility regression tests. */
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
    @Autowired private EventRepository events;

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
                .name("Location Sec Clan")
                .code("LOCSEC-" + UUID.randomUUID().toString().substring(0, 8))
                .owner(leader).build());
        clanB = clans.saveAndFlush(Clan.builder()
                .name("Other Clan")
                .code("LOCOTHER-" + UUID.randomUUID().toString().substring(0, 8))
                .owner(stranger).build());

        ClanRole administratorRole = roles.saveAndFlush(ClanRole.builder()
                .clan(clanA).code(ClanRoleType.CLAN_ADMINISTRATOR).name("Clan Administrator").build());
        membership(member, clanA, null, MembershipStatus.ACTIVE);
        membership(leader, clanA, administratorRole, MembershipStatus.ACTIVE);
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
    void nonOwnerWritesReturn403AndPersistNothingEvenWithAdministratorRole() throws Exception {
        long countBefore = locations.countByClanId(clanA.getId());
        String nameBefore = publicOne.getName();

        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content(validCreateBody()))
                .andExpect(status().isForbidden());

        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", bearer(stranger))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Mutated Name\"}"))
                .andExpect(status().isForbidden());

        mvc.perform(delete("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", bearer(banned)))
                .andExpect(status().isForbidden());

        // A role=CLAN_ADMINISTRATOR record is NOT trusted as owner. Even a role grant by
        // the real owner cannot silently delegate owner-only Location writes.
        membership(stranger, clanA, roles.findByClanIdAndCode(
                clanA.getId(), ClanRoleType.CLAN_ADMINISTRATOR).orElseThrow(), MembershipStatus.ACTIVE);
        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(stranger))
                        .contentType(MediaType.APPLICATION_JSON).content(validCreateBody()))
                .andExpect(status().isForbidden());
        assertThat(locations.countByClanId(clanA.getId())).isEqualTo(countBefore);
        assertThat(locations.findById(publicOne.getId()).orElseThrow().getName()).isEqualTo(nameBefore);
    }

    @Test
    void ownerInvalidWritePayloadsReturn400Atomically() throws Exception {
        String token = bearer(leader);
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
    void visibilityMatrixUsesOwnerAndActiveMembershipOnly() throws Exception {
        // outsider / banned / non-active: PUBLIC only.
        for (User caller : new User[]{stranger, banned}) {
            mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                            .header("Authorization", bearer(caller)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(2))
                    .andExpect(jsonPath("$.data.content[?(@.visibility != 'PUBLIC')]").doesNotExist());
        }
        // ACTIVE member sees exactly PUBLIC + MEMBERS_ONLY (4 of 6).
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.content[?(@.visibility == 'PRIVATE')]").doesNotExist());

        // owner_id, NOT CLAN_ADMINISTRATOR role, unlocks PRIVATE.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(6));
    }

    @Test
    void listPagingAndTypeFilter_areExact() throws Exception {
        // size=1 over 4 visible rows: totals stay 4, content is 1.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(member))
                        .param("page", "0").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(4))
                .andExpect(jsonPath("$.data.totalPages").value(4))
                .andExpect(jsonPath("$.data.content.length()").value(1));

        // Type filter counts only visible rows of that type.
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(member))
                        .param("type", "ANCESTRAL_HOUSE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2))
                .andExpect(jsonPath("$.data.content.length()").value(2));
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

        // Verified owner sees PRIVATE, ACTIVE member sees MEMBERS_ONLY.
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), privateOne.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), membersOnlyOne.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk());

        // Cross-clan id under the wrong clan path: 404, no leak.
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), otherClanPublic.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void selfPromotedAdministratorCannotReadMembersOnlyOrPrivateLocations() throws Exception {
        // Former self-grant exploit must now be blocked even for legacy clans.
        String attacker = bearer(stranger);
        mvc.perform(post("/api/v1/clans/{id}/members", clanA.getId())
                        .header("Authorization", attacker)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":" + stranger.getId() + "}"))
                .andExpect(status().isForbidden());
        Long administratorRoleId = roles.findByClanIdAndCode(clanA.getId(), ClanRoleType.CLAN_ADMINISTRATOR)
                .orElseThrow().getId();
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .put("/api/v1/clans/{id}/members/{userId}/role", clanA.getId(), stranger.getId())
                        .header("Authorization", attacker)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roleId\":" + administratorRoleId + "}"))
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
    @Test
    void ownerCreatesDefaultsAndTrimsFieldsWithoutClientClanId() throws Exception {
        long before = locations.countByClanId(clanA.getId());
        mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(leader))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  Nha tho moi  \",\"address\":\"  Hue  \","
                                + "\"latitude\":16.46,\"longitude\":107.59}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.clanId").value(clanA.getId()))
                .andExpect(jsonPath("$.data.name").value("Nha tho moi"))
                .andExpect(jsonPath("$.data.address").value("Hue"))
                .andExpect(jsonPath("$.data.locationType").value("OTHER"))
                .andExpect(jsonPath("$.data.visibility").value("MEMBERS_ONLY"))
                .andExpect(jsonPath("$.data.events").doesNotExist());
        assertThat(locations.countByClanId(clanA.getId())).isEqualTo(before + 1);
    }

    @Test
    void ownerPatchMergesAndInvalidUpdatesAreAtomic() throws Exception {
        String owner = bearer(leader);
        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"  Revised Name  \",\"description\":\" Text \","
                                + "\"visibility\":\"MEMBERS_ONLY\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Revised Name"))
                .andExpect(jsonPath("$.data.description").value("Text"))
                .andExpect(jsonPath("$.data.visibility").value("MEMBERS_ONLY"))
                .andExpect(jsonPath("$.data.latitude").value(16.4637));

        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Should Not Save\",\"latitude\":null}"))
                .andExpect(status().isBadRequest());
        assertThat(locations.findById(publicOne.getId()).orElseThrow().getName())
                .isEqualTo("Revised Name");

        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", owner).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"latitude\":null,\"longitude\":null}"))
                .andExpect(status().isOk());
        Location cleared = locations.findById(publicOne.getId()).orElseThrow();
        assertThat(cleared.getLatitude()).isNull();
        assertThat(cleared.getLongitude()).isNull();
    }

    @Test
    void ownerCanDeleteUnreferencedLocationAndCannotDeleteEventLocation() throws Exception {
        mvc.perform(delete("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isNoContent());
        assertThat(locations.findById(publicOne.getId())).isEmpty();

        Event event = events.saveAndFlush(Event.builder().clan(clanA)
                .location(privateOne).name("Ngay gio").build());
        mvc.perform(delete("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), privateOne.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isConflict());
        assertThat(locations.findById(privateOne.getId())).isPresent();
        assertThat(events.findById(event.getId()).orElseThrow().getLocation().getId())
                .isEqualTo(privateOne.getId());
    }

    @Test
    void ownerCannotModifyLocationFromDifferentClanAndWrongClanReturns404() throws Exception {
        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), otherClanPublic.getId())
                        .header("Authorization", bearer(leader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Take over\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), otherClanPublic.getId())
                        .header("Authorization", bearer(leader)))
                .andExpect(status().isNotFound());
        mvc.perform(patch("/api/v1/clans/{id}/locations/{locId}", clanB.getId(), otherClanPublic.getId())
                        .header("Authorization", bearer(leader)).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Take over\"}"))
                .andExpect(status().isForbidden());
        assertThat(locations.findById(otherClanPublic.getId()).orElseThrow().getName())
                .isEqualTo("Cong lang B");
    }

    @Test
    void unverifiedLegacyClanStaysPublicOnlyEvenWithAdministratorRole() throws Exception {
        Clan legacy = clans.saveAndFlush(Clan.builder().name("Old clan")
                .code("LEG-" + UUID.randomUUID().toString().substring(0, 8)).build());
        ClanRole forgedAdministrator = roles.saveAndFlush(ClanRole.builder()
                .clan(legacy).name("Old administrator").code(ClanRoleType.CLAN_ADMINISTRATOR).build());
        membership(member, legacy, forgedAdministrator, MembershipStatus.ACTIVE);
        Location oldPrivate = location(legacy, "Private old", AncestralLocationType.CEMETERY,
                LocationVisibility.PRIVATE);
        Location oldMembers = location(legacy, "Member old", AncestralLocationType.OTHER,
                LocationVisibility.MEMBERS_ONLY);
        location(legacy, "Public old", AncestralLocationType.OTHER, LocationVisibility.PUBLIC);

        mvc.perform(get("/api/v1/clans/{id}/locations", legacy.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
        for (Location hidden : new Location[]{oldPrivate, oldMembers}) {
            mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", legacy.getId(), hidden.getId())
                            .header("Authorization", bearer(member)))
                    .andExpect(status().isNotFound());
        }
        mvc.perform(post("/api/v1/clans/{id}/locations", legacy.getId())
                        .header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON).content(validCreateBody()))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonActiveMemberAndDelegatedAdministratorDoNotGetPrivateOrWrites() throws Exception {
        User inactive = newUser();
        membership(inactive, clanA, null, MembershipStatus.INACTIVE);
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(inactive)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));

        ClanRole administratorRole = roles.findByClanIdAndCode(clanA.getId(), ClanRoleType.CLAN_ADMINISTRATOR)
                .orElseThrow();
        User co = newUser();
        membership(co, clanA, administratorRole, MembershipStatus.ACTIVE);
        mvc.perform(get("/api/v1/clans/{id}/locations", clanA.getId())
                        .header("Authorization", bearer(co)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(4));
        mvc.perform(get("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), privateOne.getId())
                        .header("Authorization", bearer(co)))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/clans/{id}/locations/{locId}", clanA.getId(), publicOne.getId())
                        .header("Authorization", bearer(co)))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidCoordinatesAndEnumDoNotCreateRows() throws Exception {
        long before = locations.countByClanId(clanA.getId());
        for (String payload : new String[]{
                "{\"name\":\"Ok Name\",\"latitude\":91,\"longitude\":0}",
                "{\"name\":\"Ok Name\",\"latitude\":0,\"longitude\":181}",
                "{\"name\":\"Ok Name\",\"latitude\":16}",
                "{\"name\":\"Ok Name\",\"locationType\":\"BAD\"}",
                "{\"name\":\"Ok Name\",\"visibility\":\"BAD\"}",
                "{\"name\":\"Ok Name\",\"ownerId\":1}",
                "{\"name\":\"x\"}"}) {
            mvc.perform(post("/api/v1/clans/{id}/locations", clanA.getId())
                            .header("Authorization", bearer(leader))
                            .contentType(MediaType.APPLICATION_JSON).content(payload))
                    .andExpect(status().isBadRequest());
        }
        assertThat(locations.countByClanId(clanA.getId())).isEqualTo(before);
    }

}

