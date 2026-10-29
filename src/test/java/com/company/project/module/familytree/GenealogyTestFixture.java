package com.company.project.module.familytree;

import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

public abstract class GenealogyTestFixture {
    @Autowired protected MockMvc mvc;
    @Autowired protected ObjectMapper json;
    @Autowired protected JwtTokenProvider tokens;
    @Autowired protected UserRepository users;
    @Autowired protected ClanRepository clans;
    @Autowired protected ClanMembershipRepository memberships;
    @Autowired protected FamilyTreeRepository trees;
    @Autowired protected FamilyMemberRepository members;
    @Autowired private SubscriptionSettingsRepository subscriptionSettings;

    /**
     * FREE fallback của subscription cần dòng settings id=1; production có
     * SubscriptionProvisioning (chạy khi bật app.subscription.initialize-settings),
     * test H2 seed tại đây để mọi context thấy cùng trạng thái như DB đã provision.
     */
    @BeforeEach
    void ensureSubscriptionSettings() {
        if (!subscriptionSettings.existsById(1L)) {
            SubscriptionSettings row = new SubscriptionSettings();
            row.setId(1L);
            row.setFreeMaxTrees(100);
            row.setFreeMaxMembers(100000);
            row.setNewOrdersEnabled(true);
            row.setRenewalsEnabled(true);
            row.setCheckoutTtlMinutes(15);
            subscriptionSettings.saveAndFlush(row);
        }
    }


    protected User newUser() {
        return users.saveAndFlush(
                User.builder()
                        .email("genealogy-" + UUID.randomUUID() + "@example.test")
                        .fullName("Test user")
                        .passwordHash("unused-in-jwt-fixture")
                        .status(UserStatus.ACTIVE)
                        .build());
    }

    protected Clan newClan(User owner) {
        return clans.saveAndFlush(
                Clan.builder()
                        .code("G-" + UUID.randomUUID())
                        .name("Test clan")
                        .owner(owner)
                        .build());
    }

    protected FamilyTree newTree(Clan clan) {
        return trees.saveAndFlush(FamilyTree.builder().name("Test genealogy").clan(clan).build());
    }

    protected FamilyMember newMember(FamilyTree tree, String name) {
        return members.saveAndFlush(FamilyMember.builder().fullName(name).familyTree(tree).build());
    }

    protected void membership(User user, Clan clan, MembershipStatus status) {
        memberships.saveAndFlush(
                ClanMembership.builder().user(user).clan(clan).status(status).build());
    }

    protected String bearer(User user) {
        return "Bearer " + tokens.generateAccessToken(user.getId());
    }
}
