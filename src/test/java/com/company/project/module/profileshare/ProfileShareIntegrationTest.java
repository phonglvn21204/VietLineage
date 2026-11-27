package com.company.project.module.profileshare;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.profileshare.repository.ProfileShareRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.ResultActions;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class ProfileShareIntegrationTest extends GenealogyTestFixture {
    @Autowired ProfileShareRepository shares;
    @Autowired MemberAccountLinkRepository links;
    User owner, self, outsider;
    FamilyTree tree;
    FamilyMember member;

    @BeforeEach
    void setup() {
        owner = newUser();
        self = newUser();
        outsider = newUser();
        tree = newTree(newClan(owner));
        member = newMember(tree, "Người chưa có tài khoản");
        member.setBiography("Private biography");
        member.setHometown("Private hometown");
        member.setAvatarUrl("https://example.test/avatar.png");
        member = members.saveAndFlush(member);
        membership(self, tree.getClan(), MembershipStatus.ACTIVE);
    }

    @Test
    void anonymousSeesOnlySelectedFieldsWithoutIdsOrContactDetails() throws Exception {
        JsonNode created = create(owner, route(), settings());
        String token = token(created);
        mvc.perform(get(publicRoute(token))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Robots-Tag", "noindex, nofollow, noarchive"))
                .andExpect(jsonPath("$.data.fields.fullName").value(member.getFullName()))
                .andExpect(jsonPath("$.data.fields.biography").doesNotExist())
                .andExpect(jsonPath("$.data.fields.hometown").doesNotExist())
                .andExpect(jsonPath("$.data.memberId").doesNotExist())
                .andExpect(jsonPath("$.data.userId").doesNotExist())
                .andExpect(jsonPath("$.data.fields.email").doesNotExist());
        var row = shares.findByMemberId(member.getId()).orElseThrow();
        assertThat(row.getTokenHash()).hasSize(64).doesNotContain(token);
        mvc.perform(get(route()).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.data.sharePath").isEmpty());
    }

    @Test
    void rotationAndRevocationInvalidateOldQrAndRejectStaleWrites() throws Exception {
        JsonNode first = create(owner, route(), settings());
        String payload = settings().replace("\"expectedVersion\":null", "\"expectedVersion\":" + first.path("version"));
        JsonNode second = create(owner, route(), payload);
        mvc.perform(get(publicRoute(token(first)))).andExpect(status().isNotFound());
        mvc.perform(get(publicRoute(token(second)))).andExpect(status().isOk());
        write(owner, route(), payload).andExpect(status().isConflict());
        write(owner, route() + "/revoke", json.writeValueAsString(Map.of("expectedVersion", second.path("version").asLong())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.active").value(false));
        mvc.perform(get(publicRoute(token(second)))).andExpect(status().isNotFound());
    }

    @Test
    void userSharesOwnAccountWithoutClanOrProfileAndCannotSelectPrivateFields() throws Exception {
        JsonNode created = create(outsider, "/api/v1/users/me/profile-share", "{\"fields\":[\"fullName\",\"avatarUrl\"]}");
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.kind").value("USER"))
                .andExpect(jsonPath("$.data.fields.fullName").value(outsider.getFullName()));
        write(outsider, "/api/v1/users/me/profile-share", "{\"fields\":[\"email\"]}").andExpect(status().isBadRequest());
        write(outsider, "/api/v1/users/me/profile-share", "{\"fields\":[\"fullName\"],\"userId\":"
                + owner.getId() + "}").andExpect(status().isBadRequest());
        assertThat(shares.findByUserId(owner.getId())).isEmpty();
    }

    @Test
    void onlyOwnerOrConfirmedSelfCanManageAndNoRoleNameGrantsAccess() throws Exception {
        mvc.perform(get(route())).andExpect(status().isUnauthorized());
        write(outsider, route(), settings()).andExpect(status().isForbidden());
        write(self, route(), settings()).andExpect(status().isForbidden());
        member.setUser(self);
        member = members.saveAndFlush(member);
        write(self, route(), settings()).andExpect(status().isForbidden());
        var link = link(AccountLinkStatus.PENDING);
        write(self, route(), settings()).andExpect(status().isForbidden());
        confirm(link);
        JsonNode created = create(self, route(), settings().replace("\"consentConfirmed\":true", "\"consentConfirmed\":false"));
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isOk());
        link = links.findById(link.getId()).orElseThrow();
        link.setStatus(AccountLinkStatus.REVOKED);
        link.setConfirmedMember(null);
        link.setConfirmedUser(null);
        links.saveAndFlush(link);
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isNotFound());
    }

    @Test
    void ownerRequiresConsentForLivingOrUnknownPersonButNotDeceased() throws Exception {
        String noConsent = settings().replace("\"consentConfirmed\":true", "\"consentConfirmed\":false");
        write(owner, route(), noConsent).andExpect(status().isConflict());
        member.setLifeStatus(LifeStatus.DECEASED);
        member = members.saveAndFlush(member);
        create(owner, route(), settings().replace("\"consentConfirmed\":true", "\"consentConfirmed\":false"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"restricted", "archived", "erasure", "erased", "merged", "unknown"})
    void privateOrInactiveProfileCannotBeSharedAndExistingLinkStops(String state) throws Exception {
        JsonNode created = create(owner, route(), settings());
        switch (state) {
            case "restricted" -> member.setVisibility(GenealogyVisibility.RESTRICTED);
            case "archived" -> member.setArchived(true);
            case "erasure" -> member.setErasurePending(true);
            case "erased" -> member.setDirectIdentifiersRemoved(true);
            case "merged" -> member.setMergedInto(newMember(tree, "Other"));
            case "unknown" -> member.setUnknownName(true);
            default -> throw new AssertionError();
        }
        member = members.saveAndFlush(member);
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isNotFound());
        write(owner, route(), settings()).andExpect(status().isConflict());
        write(owner, route() + "/revoke", "{\"expectedVersion\":" + created.path("version") + "}")
                .andExpect(status().isOk());
    }

    @Test
    void expiryMissingTokenAndDisabledAccountAreIndistinguishable() throws Exception {
        JsonNode created = create(owner, route(), settings());
        var row = shares.findByMemberId(member.getId()).orElseThrow();
        row.setExpiresAt(Instant.now().minusSeconds(1));
        shares.saveAndFlush(row);
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isNotFound());
        mvc.perform(get(publicRoute("A".repeat(43)))).andExpect(status().isNotFound());
        mvc.perform(get(publicRoute("invalid"))).andExpect(status().isNotFound());
        JsonNode account = create(outsider, "/api/v1/users/me/profile-share", "{\"fields\":[\"fullName\"]}");
        outsider.setStatus(UserStatus.BANNED);
        users.saveAndFlush(outsider);
        mvc.perform(get(publicRoute(token(account)))).andExpect(status().isNotFound());
    }

    @Test
    void profileEditDoesNotPublishUnreviewedContentOrReviveOldShare() throws Exception {
        JsonNode created = create(owner, route(), settings());
        member.setFullName("Changed private name");
        member = members.saveAndFlush(member);
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isNotFound());
        member.setFullName("Người chưa có tài khoản");
        members.saveAndFlush(member);
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isNotFound());
    }

    @Test
    void ownershipTransferAndMembershipRemovalStopExistingShares() throws Exception {
        JsonNode created = create(owner, route(), settings());
        var clan = clans.findById(tree.getClan().getId()).orElseThrow();
        clan.setOwner(outsider);
        clans.saveAndFlush(clan);
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isNotFound());
        confirm(link(AccountLinkStatus.PENDING));
        JsonNode shared = create(self, route(), settings().replace("\"expectedVersion\":null", "\"expectedVersion\":0"));
        var membership = memberships.findByUserIdAndClanId(self.getId(), clan.getId()).orElseThrow();
        membership.setStatus(MembershipStatus.REMOVED);
        memberships.saveAndFlush(membership);
        mvc.perform(get(publicRoute(token(shared)))).andExpect(status().isNotFound());
    }

    @Test
    void richDatesPreservePrecisionWithoutSourceNotesAndUnsafeAvatarIsOmitted() throws Exception {
        var date = GenealogyDate.exact(LocalDate.of(1990, 2, 3));
        date.setRawText("Private source note");
        member.setBirthDate(date);
        member.setAvatarUrl("https://example.test/private.png?signature=secret");
        member = members.saveAndFlush(member);
        JsonNode created = create(owner, route(), settings().replace("[\"fullName\"]", "[\"birthDate\",\"avatarUrl\"]"));
        mvc.perform(get(publicRoute(token(created)))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fields.birthDate.precision").value("DAY"))
                .andExpect(jsonPath("$.data.fields.birthDate.year").value(1990))
                .andExpect(jsonPath("$.data.fields.birthDate.rawText").doesNotExist())
                .andExpect(jsonPath("$.data.fields.avatarUrl").doesNotExist())
                .andExpect(jsonPath("$.data.fields.fullName").doesNotExist());
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "{\"fields\":[]}", "{\"fields\":[\"email\"]}",
            "{\"fields\":[\"fullName\",\"fullName\"]}", "{\"fields\":[\"fullName\"],\"extra\":1}",
            "{\"fields\":[\"fullName\"],\"expiresAt\":\"2000-01-01T00:00:00Z\"}",
            "{\"fields\":[\"fullName\"],\"expectedVersion\":\"0\"}",
            "{\"fields\":[\"fullName\"],\"consentConfirmed\":\"true\"}",
            "{\"fields\":[\"fullName\"],\"fields\":[\"avatarUrl\"]}",
            "{\"fields\":[\"fullName\"]} {}"})
    void rejectsMalformedOrOverbroadInput(String input) throws Exception {
        write(owner, "/api/v1/users/me/profile-share", input).andExpect(status().isBadRequest());
    }

    private MemberAccountLink link(AccountLinkStatus status) {
        return links.saveAndFlush(MemberAccountLink.builder().familyTree(tree).member(member)
                .targetUser(self).proposedBy(owner).status(status).build());
    }

    private void confirm(MemberAccountLink link) {
        link.setStatus(AccountLinkStatus.CONFIRMED);
        link.setConfirmedMember(member);
        link.setConfirmedUser(self);
        links.saveAndFlush(link);
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/members/" + member.getId() + "/profile-share";
    }

    private String settings() {
        return "{\"fields\":[\"fullName\"],\"expectedVersion\":null,\"expectedMemberVersion\":"
                + member.getVersion() + ",\"consentConfirmed\":true}";
    }

    private ResultActions write(User user, String route, String body) throws Exception {
        return mvc.perform(post(route).header("Authorization", bearer(user)).contentType("application/json").content(body));
    }

    private JsonNode create(User user, String route, String body) throws Exception {
        return json.readTree(write(user, route, body).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString()).path("data");
    }

    private String token(JsonNode created) {
        return created.path("sharePath").asText().substring("/shared/profiles/".length());
    }

    private String publicRoute(String token) {
        return "/api/v1/public/profiles/" + token;
    }
}
