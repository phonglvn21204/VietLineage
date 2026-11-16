package com.company.project.module.donation.service.impl;

import com.company.project.module.donation.entity.SePayReconciliationCursor;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.model.SePayTransaction;
import com.company.project.module.donation.model.SePayTransactionPage;
import com.company.project.module.donation.repository.SePayReconciliationCursorRepository;
import com.company.project.module.donation.service.SePayDonationService;
import com.company.project.module.donation.service.SePayReconciliationService;
import com.company.project.module.donation.support.SePayBankAccountAccess;
import com.company.project.module.donation.support.SePayBankAccountAccess.ReconciliationAccount;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.donation.validator.SePayIpnValidator;
import jakarta.persistence.EntityManager;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import lombok.extern.slf4j.Slf4j;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@Slf4j
class SePayReconciliationServiceImpl implements SePayReconciliationService {
    private static final int PAGE_SIZE = 100;
    private static final long LEASE_SECONDS = 120;
    private final SePayBankAccountAccess accountAccess;
    private final SePayBankHubClient client;
    private final SePayBankHubProperties properties;
    private final SePayIpnValidator validator;
    private final SePayDonationService inbox;
    private final SePayReconciliationCursorRepository cursors;
    private final EntityManager em;
    private final TransactionTemplate tx;

    SePayReconciliationServiceImpl(SePayBankAccountAccess accountAccess, SePayBankHubClient client,
            SePayBankHubProperties properties, SePayIpnValidator validator, SePayDonationService inbox,
            SePayReconciliationCursorRepository cursors, EntityManager em, PlatformTransactionManager manager) {
        this.accountAccess = accountAccess;
        this.client = client;
        this.properties = properties;
        this.validator = validator;
        this.inbox = inbox;
        this.cursors = cursors;
        this.em = em;
        this.tx = new TransactionTemplate(manager);
        this.tx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.tx.setTimeout(5);
    }

    @Override
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public int sweep(int maximumAccounts, int maximumPagesPerAccount) {
        if (!properties.isEnabled()) {
            return 0;
        }
        int accountLimit = Math.max(1, Math.min(maximumAccounts, 100));
        int pageLimit = Math.max(1, Math.min(maximumPagesPerAccount, 20));
        Map<String, Instant> lastAttempts = new HashMap<>();
        cursors.findByEnvironment(properties.getEnvironment()).forEach(c ->
                lastAttempts.put(c.getBankAccountXid(), Objects.requireNonNullElse(c.getLastAttemptAt(), Instant.EPOCH)));
        List<ReconciliationAccount> candidates = accountAccess.reconciliationAccounts().stream()
                .filter(a -> properties.getEnvironment().equals(a.environment()))
                .sorted(Comparator.comparing((ReconciliationAccount a) -> lastAttempts.getOrDefault(a.bankAccountXid(), Instant.EPOCH))
                        .thenComparing(ReconciliationAccount::bankAccountXid)).toList();
        int claimed = 0;
        int admittedPages = 0;
        for (ReconciliationAccount account : candidates) {
            if (claimed >= accountLimit) {
                break;
            }
            Claim claim;
            try {
                claim = claim(account);
            } catch (RuntimeException ex) {
                log.warn("Donation bank reconciliation claim deferred: type={}", ex.getClass().getSimpleName());
                continue;
            }
            if (claim == null) {
                continue;
            }
            claimed++;
            try {
                for (int i = 0; i < pageLimit; i++) {
                    // No persistence context or transaction is open during token acquisition or provider HTTP.
                    SePayTransactionPage page = client.listTransactions(claim.companyId(), claim.account(),
                            claim.from(), claim.to(), claim.page(), PAGE_SIZE);
                    validate(page, claim);
                    for (SePayTransaction item : page.transactions()) {
                        Long eventId = inbox.receive(validator.normalize(item.bankAccountXid(), item.transactionId(),
                                item.brandName(), item.accountNumber(), item.virtualAccount(), item.paymentCode(),
                                item.content(), item.transferType(), item.amount(), item.referenceNumber(), item.transactionDate()));
                        inbox.process(eventId);
                    }
                    Claim next = checkpoint(claim, page.hasMore());
                    if (next == null) {
                        break;
                    }
                    admittedPages++;
                    if (!page.hasMore()) {
                        break;
                    }
                    claim = next;
                }
            } catch (RuntimeException ex) {
                // Partially admitted pages replay from the same page; provider transaction uniqueness handles overlap.
                log.warn("Donation bank reconciliation deferred: type={}", ex.getClass().getSimpleName());
            } finally {
                release(claim);
            }
        }
        return admittedPages;
    }

    private Claim claim(ReconciliationAccount account) {
        try {
            return tx.execute(status -> claimLocked(account));
        } catch (DataIntegrityViolationException ex) {
            // Concurrent first use may insert the same unique account cursor. Retry in a clean transaction.
            return tx.execute(status -> claimLocked(account));
        }
    }

    private Claim claimLocked(ReconciliationAccount account) {
        var id = cursors.lockId(account.environment(), account.bankAccountXid());
        SePayReconciliationCursor cursor = id.map(value -> {
            SePayReconciliationCursor found = cursors.findById(value).orElseThrow();
            em.refresh(found);
            return found;
        }).orElseGet(() -> cursors.saveAndFlush(SePayReconciliationCursor.builder().environment(account.environment())
                .bankAccountXid(account.bankAccountXid()).companyId(account.companyId()).build()));
        Instant now = Instant.now();
        if (cursor.getLeaseToken() != null && cursor.getLeaseUntil().isAfter(now)) {
            return null;
        }
        LocalDate today = LocalDate.now(DonationWindow.BUSINESS_ZONE);
        if (cursor.getWindowFrom() == null) {
            LocalDate from = cursor.getLastCompletedThrough() == null ? initialFrom(account, today)
                    : cursor.getLastCompletedThrough().minusDays(1);
            cursor.setWindowFrom(from.isAfter(today) ? today : from);
            cursor.setWindowTo(today);
            cursor.setNextPage(1);
        }
        cursor.setCompanyId(account.companyId());
        cursor.setLeaseToken(UUID.randomUUID().toString());
        cursor.setLeaseUntil(now.plusSeconds(LEASE_SECONDS));
        cursor.setLastAttemptAt(now);
        cursors.flush();
        return snapshot(cursor);
    }

    private LocalDate initialFrom(ReconciliationAccount account, LocalDate today) {
        LocalDateTime first = em.createQuery("select min(p.issuedAt) from DonationPaymentIntent p "
                        + "where p.environment=:environment and p.bankAccountXid=:account", LocalDateTime.class)
                .setParameter("environment", account.environment()).setParameter("account", account.bankAccountXid())
                .getSingleResult();
        return first == null ? today.minusDays(1) : first.toLocalDate();
    }

    private Claim checkpoint(Claim claim, boolean hasMore) {
        return tx.execute(status -> {
            SePayReconciliationCursor cursor = locked(claim);
            if (cursor == null) {
                return null;
            }
            if (hasMore) {
                cursor.setNextPage(Math.addExact(claim.page(), 1));
                cursor.setLeaseUntil(Instant.now().plusSeconds(LEASE_SECONDS));
            } else {
                cursor.setLastCompletedThrough(cursor.getWindowTo());
                cursor.setWindowFrom(null);
                cursor.setWindowTo(null);
                cursor.setNextPage(1);
                cursor.setLeaseToken(null);
                cursor.setLeaseUntil(null);
            }
            cursors.flush();
            return snapshot(cursor);
        });
    }

    private void release(Claim claim) {
        try {
            tx.executeWithoutResult(status -> {
                SePayReconciliationCursor cursor = locked(claim);
                if (cursor != null) {
                    cursor.setLeaseToken(null);
                    cursor.setLeaseUntil(null);
                }
            });
        } catch (RuntimeException ex) {
            // An abandoned lease expires; never reset another worker's token or cursor position.
            log.warn("Donation bank reconciliation lease release deferred: type={}", ex.getClass().getSimpleName());
        }
    }

    private SePayReconciliationCursor locked(Claim claim) {
        var id = cursors.lockId(claim.environment(), claim.account());
        if (id.isEmpty()) {
            return null;
        }
        SePayReconciliationCursor cursor = cursors.findById(id.get()).orElseThrow();
        em.refresh(cursor);
        if (!Objects.equals(cursor.getLeaseToken(), claim.token()) || cursor.getLeaseUntil() == null
                || !cursor.getLeaseUntil().isAfter(Instant.now()) || cursor.getNextPage() != claim.page()
                || !Objects.equals(cursor.getWindowFrom(), claim.from()) || !Objects.equals(cursor.getWindowTo(), claim.to())) {
            return null;
        }
        return cursor;
    }

    private void validate(SePayTransactionPage page, Claim claim) {
        if (page == null || page.currentPage() != claim.page() || page.perPage() != PAGE_SIZE
                || page.transactions().size() > PAGE_SIZE || (page.hasMore() && page.transactions().isEmpty())) {
            throw DonationException.sepayUnavailable();
        }
        for (SePayTransaction item : page.transactions()) {
            if (!claim.account().equals(item.bankAccountXid()) || !claim.companyId().equals(item.companyXid())
                    || item.transactionDate() == null || item.transactionDate().toLocalDate().isBefore(claim.from())
                    || item.transactionDate().toLocalDate().isAfter(claim.to())) {
                throw DonationException.sepayUnavailable();
            }
        }
    }

    private Claim snapshot(SePayReconciliationCursor cursor) {
        return new Claim(cursor.getEnvironment(), cursor.getBankAccountXid(), cursor.getCompanyId(),
                cursor.getWindowFrom(), cursor.getWindowTo(), cursor.getNextPage(), cursor.getLeaseToken());
    }

    private record Claim(String environment, String account, String companyId, LocalDate from, LocalDate to,
            int page, String token) {
    }
}
