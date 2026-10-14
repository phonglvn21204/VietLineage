package com.company.project.module.donation;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.DonationCommand;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.enums.DonationCommandOperation;
import com.company.project.module.donation.enums.DonationRecordOrigin;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.user.entity.User;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DonationModelTest {
    @Autowired private EntityManager em;
    @Autowired private EntityManagerFactory factory;
    @Autowired private PlatformTransactionManager transactions;

    @Test
    void legacyDefaultsDoNotFabricateBankConfirmation() {
        for (Donation donation : new Donation[]{new Donation(), Donation.builder().build()}) {
            assertThat(donation.getVersion()).isZero();
            assertThat(donation.getRecordOrigin()).isEqualTo(DonationRecordOrigin.LEGACY_UNRECONCILED);
            assertThat(donation.getConfirmedAmount()).isNull();
            assertThat(donation.getCampaign()).isNull();
        }
        assertThat(FundAccount.builder().build().isEnabled()).isFalse();
        assertThat(DonationCampaign.builder().build().getStatus()).isEqualTo(DonationCampaignStatus.DRAFT);
    }

    @Test
    void legacyFractionAndUnknownCurrencySurviveCommitWithoutReconciliation() {
        long id = tx().execute(status -> {
            Donation donation = fixture();
            donation.setRecordOrigin(DonationRecordOrigin.LEGACY_UNRECONCILED);
            donation.setCampaign(null);
            donation.setFundAccountVersion(null);
            donation.setConfirmedAmount(null);
            donation.setRefundedAmount(null);
            donation.setReservedRefundAmount(null);
            donation.setAllocatedAmount(null);
            donation.setAmount(new BigDecimal("10.25"));
            donation.setCurrency("LEGACY");
            donation.setStatus(null);
            em.persist(donation);
            return donation.getId();
        });
        tx().executeWithoutResult(status -> {
            Donation saved = em.find(Donation.class, id);
            assertThat(saved.getAmount()).isEqualByComparingTo("10.25");
            assertThat(saved.getCurrency()).isEqualTo("LEGACY");
            assertThat(saved.getStatus()).isNull();
            assertThat(saved.getConfirmedAmount()).isNull();
            assertThat(saved.getRecordOrigin()).isEqualTo(DonationRecordOrigin.LEGACY_UNRECONCILED);
        });
    }

    @Test
    void accountSnapshotCampaignDonationAndAppliedCommandRoundTrip() {
        long id = tx().execute(status -> {
            Donation donation = fixture();
            em.persist(donation);
            em.persist(DonationCommand.builder().principal(donation.getDonor())
                    .operation(DonationCommandOperation.CREATE_DONATION).idempotencyKey("synthetic-key")
                    .requestDigest("a".repeat(64)).donation(donation).resultVersion(0).build());
            return donation.getId();
        });
        tx().executeWithoutResult(status -> {
            Donation saved = em.find(Donation.class, id);
            assertThat(saved.getRecordOrigin()).isEqualTo(DonationRecordOrigin.MVP_RECORDED);
            assertThat(saved.getStatus()).isEqualTo(DonationStatus.PENDING);
            assertThat(saved.getAmount()).isEqualByComparingTo("100");
            assertThat(saved.getConfirmedAmount()).isEqualByComparingTo("0");
            assertThat(saved.getFundAccountVersion().getFundAccount().getIdentity().getAccountNumber())
                    .isEqualTo("0000123");
            assertThat(saved.getCampaign().getClan().getId()).isEqualTo(saved.getClan().getId());
            assertThat(saved.getCreatedAt()).isNotNull();
            DonationCommand command = em.createQuery(
                    "select c from DonationCommand c where c.donation.id = :id", DonationCommand.class)
                    .setParameter("id", id).getSingleResult();
            assertThat(command.getOperation()).isEqualTo(DonationCommandOperation.CREATE_DONATION);
            assertThat(command.getResultVersion()).isZero();
        });
    }

    @Test
    void immutableDeclarationIsNotReplacedThroughOrmSetter() {
        long id = tx().execute(status -> {
            Donation donation = fixture();
            em.persist(donation);
            return donation.getId();
        });
        tx().executeWithoutResult(status -> em.find(Donation.class, id).setAmount(new BigDecimal("200")));
        tx().executeWithoutResult(status ->
                assertThat(em.find(Donation.class, id).getAmount()).isEqualByComparingTo("100"));
    }

    @Test
    void donationDeletionDoesNotCascadeIntoAccountCampaignOrUser() {
        long id = tx().execute(status -> {
            Donation donation = fixture();
            em.persist(donation);
            return donation.getId();
        });
        tx().executeWithoutResult(status -> {
            Donation donation = em.find(Donation.class, id);
            long campaignId = donation.getCampaign().getId();
            long snapshotId = donation.getFundAccountVersion().getId();
            long donorId = donation.getDonor().getId();
            em.remove(donation);
            em.flush();
            assertThat(em.find(DonationCampaign.class, campaignId)).isNotNull();
            assertThat(em.find(FundAccountVersion.class, snapshotId)).isNotNull();
            assertThat(em.find(User.class, donorId)).isNotNull();
        });
    }

    @Test
    void twoIndependentTransactionsRejectStaleDonationUpdate() {
        long id = tx().execute(status -> {
            Donation donation = fixture();
            em.persist(donation);
            return donation.getId();
        });
        EntityManager first = factory.createEntityManager();
        EntityManager second = factory.createEntityManager();
        try {
            first.getTransaction().begin();
            second.getTransaction().begin();
            Donation a = first.find(Donation.class, id);
            Donation b = second.find(Donation.class, id);
            a.setMessage("first update");
            b.setMessage("stale update");
            first.getTransaction().commit();
            assertThrows(OptimisticLockException.class, second::flush);
        } finally {
            if (first.getTransaction().isActive()) {
                first.getTransaction().rollback();
            }
            if (second.getTransaction().isActive()) {
                second.getTransaction().rollback();
            }
            first.close();
            second.close();
        }
        tx().executeWithoutResult(status -> {
            Donation saved = em.find(Donation.class, id);
            assertThat(saved.getVersion()).isEqualTo(1);
            assertThat(saved.getMessage()).isEqualTo("first update");
        });
    }

    private Donation fixture() {
        String unique = UUID.randomUUID().toString();
        User user = User.builder().email(unique + "@example.invalid").passwordHash("unused-fixture").build();
        em.persist(user);
        Clan clan = Clan.builder().code(unique).name("Synthetic clan").owner(user).build();
        em.persist(clan);
        FundAccountIdentity identity = FundAccountIdentity.builder().bankSource("FAKE-" + unique)
                .accountNumber("0000123").build();
        em.persist(identity);
        FundAccount account = FundAccount.builder().clan(clan).identity(identity).createdBy(user).build();
        em.persist(account);
        FundAccountVersion snapshot = FundAccountVersion.builder().fundAccount(account).clan(clan)
                .configVersion(0).holderName("Synthetic holder").recordedBy(user).build();
        em.persist(snapshot);
        DonationCampaign campaign = DonationCampaign.builder().clan(clan).fundAccountVersion(snapshot)
                .name("Synthetic draft").build();
        em.persist(campaign);
        return Donation.builder().clan(clan).donor(user).campaign(campaign).fundAccountVersion(snapshot)
                .recordOrigin(DonationRecordOrigin.MVP_RECORDED).amount(new BigDecimal("100"))
                .confirmedAmount(BigDecimal.ZERO).refundedAmount(BigDecimal.ZERO)
                .reservedRefundAmount(BigDecimal.ZERO).allocatedAmount(BigDecimal.ZERO)
                .currency("VND").status(DonationStatus.PENDING).build();
    }

    private TransactionTemplate tx() {
        return new TransactionTemplate(transactions);
    }
}
