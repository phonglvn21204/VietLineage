package com.company.project.module.clan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.dto.request.TransferClanOwnershipRequest;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionOrder;
import com.company.project.module.subscription.enums.SubscriptionOrderState;
import com.company.project.module.subscription.repository.SubscriptionOrderRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@SpringBootTest
@AutoConfigureMockMvc
class ClanOwnershipTransferIntegrationTest extends GenealogyTestFixture {

    @Autowired
    private ClanRepository clanRepository;

    @Autowired
    private ClanMembershipRepository membershipRepository;

    @Autowired
    private SubscriptionOrderRepository orderRepository;

    @Autowired
    private SubscriptionRepository subscriptionRepository;

    private User owner;
    private User member;
    private User outsider;
    private Clan clan;

    @BeforeEach
    void setup() {
        owner = newUser();
        member = newUser();
        outsider = newUser();
        clan = newClan(owner);
        membership(member, clan, MembershipStatus.ACTIVE);
    }

    @Test
    @org.springframework.transaction.annotation.Transactional
    void transferOwnership_success() throws Exception {
        TransferClanOwnershipRequest request = TransferClanOwnershipRequest.builder()
                .newOwnerUserId(member.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clan.getId() + "/transfer-ownership")
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.id").value(clan.getId()));

        Clan updated = clanRepository.findById(clan.getId()).orElseThrow();
        assertThat(updated.getOwner().getId()).isEqualTo(member.getId());

        // Ownership transfer leaves exactly the new owner as administrator.
        var formerOwnerMembership = membershipRepository.findByUserIdAndClanId(owner.getId(), clan.getId()).orElseThrow();
        assertThat(formerOwnerMembership.getRole().getCode()).isEqualTo(ClanRoleType.CLAN_MEMBER);

        // Verify new owner is also assigned CLAN_ADMINISTRATOR role
        var newOwnerMembership = membershipRepository.findByUserIdAndClanId(member.getId(), clan.getId()).orElseThrow();
        assertThat(newOwnerMembership.getRole().getCode()).isEqualTo(ClanRoleType.CLAN_ADMINISTRATOR);
    }

    @Test
    void transferOwnership_toSelf_fails() throws Exception {
        TransferClanOwnershipRequest request = TransferClanOwnershipRequest.builder()
                .newOwnerUserId(owner.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clan.getId() + "/transfer-ownership")
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("CLAN_OWNER_SAME_USER"));
    }

    @Test
    void transferOwnership_notMember_fails() throws Exception {
        TransferClanOwnershipRequest request = TransferClanOwnershipRequest.builder()
                .newOwnerUserId(outsider.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clan.getId() + "/transfer-ownership")
                        .header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("NEW_OWNER_NOT_CLAN_MEMBER"));
    }

    @Test
    void transferOwnership_notOwner_fails() throws Exception {
        TransferClanOwnershipRequest request = TransferClanOwnershipRequest.builder()
                .newOwnerUserId(owner.getId())
                .build();

        mvc.perform(post("/api/v1/clans/" + clan.getId() + "/transfer-ownership")
                        .header("Authorization", bearer(member))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().isForbidden());
    }

    @Test
    void clanSubscriptionOrders_returnsAllOrdersOfClan() throws Exception {
        Subscription plan = subscriptionRepository.findAll().stream().findFirst().orElseGet(() ->
                subscriptionRepository.save(Subscription.builder()
                        .name("Test Plan").code("TEST_PLAN").currency("VND").price(BigDecimal.valueOf(100000))
                        .durationDays(30).version(1L).saleEnabled(true).build()));

        // Create an order paid by owner for this clan
        orderRepository.save(SubscriptionOrder.builder()
                .buyer(owner)
                .clan(clan)
                .subscription(plan)
                .orderCode("TEST-ORDER-" + UUID.randomUUID())
                .amount(BigDecimal.valueOf(100000))
                .currency("VND")
                .orderState(SubscriptionOrderState.PAID)
                .paymentExpiresAt(Instant.now().plusSeconds(3600))
                .build());

        // Clan reader/owner can list clan orders
        mvc.perform(get("/api/v1/clans/" + clan.getId() + "/subscription-orders")
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].clanId").value(clan.getId()));

        // Clan member can also view clan orders
        mvc.perform(get("/api/v1/clans/" + clan.getId() + "/subscription-orders")
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }
}
