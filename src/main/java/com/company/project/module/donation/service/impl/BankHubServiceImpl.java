package com.company.project.module.donation.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.dto.request.BankHubEventRequest;
import com.company.project.module.donation.dto.request.BankHubLinkRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.BankHubAccountResponse;
import com.company.project.module.donation.dto.response.BankHubLinkResponse;
import com.company.project.module.donation.dto.response.BankHubStatusResponse;
import com.company.project.module.donation.entity.BankHubAccount;
import com.company.project.module.donation.entity.BankHubConnection;
import com.company.project.module.donation.entity.BankHubEvent;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.exception.BankHubException;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.model.SePayCompany;
import com.company.project.module.donation.model.SePayLinkToken;
import com.company.project.module.donation.repository.BankHubAccountRepository;
import com.company.project.module.donation.repository.BankHubConnectionRepository;
import com.company.project.module.donation.repository.BankHubEventRepository;
import com.company.project.module.donation.repository.FundAccountIdentityRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.donation.repository.FundAccountVersionRepository;
import com.company.project.module.donation.service.BankHubService;
import com.company.project.module.donation.support.BankHubVerifiedAccount;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.SePayBankHubClient;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
class BankHubServiceImpl implements BankHubService {
    private static final long SESSION_SECONDS = 1800;
    private final DonationAuthorization auth;
    private final SePayBankHubProperties properties;
    private final SePayBankHubClient client;
    private final BankHubConnectionRepository connections;
    private final BankHubAccountRepository linkedAccounts;
    private final BankHubEventRepository events;
    private final FundAccountRepository funds;
    private final FundAccountIdentityRepository identities;
    private final FundAccountVersionRepository snapshots;
    private final PlatformTransactionManager transactions;
    private final EntityManager em;

    @Override
    @Transactional(readOnly = true)
    public BankHubStatusResponse status(Long callerId, Long clanId) {
        Clan clan = auth.owner(auth.caller(callerId), clanId);
        BankHubConnection connection = connections.findByClanId(clanId).orElse(null);
        if (connection == null) {
            return new BankHubStatusResponse(properties.isEnabled(), properties.getEnvironment(), 0,
                    "DISCONNECTED", true, null);
        }
        boolean authorized = connection.getAuthorizedBy() != null
                && connection.getAuthorizedBy().getId().equals(clan.getOwner().getId())
                && properties.getEnvironment().equals(connection.getEnvironment());
        boolean pending = connection.getRequestId() != null && connection.getLinkExpiresAt() != null
                && connection.getLinkExpiresAt().isAfter(Instant.now());
        return new BankHubStatusResponse(properties.isEnabled(), connection.getEnvironment(), connection.getVersion(),
                pending ? "PENDING" : authorized ? "CONNECTED" : "REAUTHORIZATION_REQUIRED", !authorized,
                pending ? connection.getLinkExpiresAt() : null);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<BankHubAccountResponse> accounts(Long callerId, Long clanId, DonationListRequest request) {
        Clan clan = auth.owner(auth.caller(callerId), clanId);
        var page = linkedAccounts.findByClanId(clanId, PageRequest.of(request.page(), request.size(), Sort.by("id").descending()));
        return PageResponse.from(page, page.getContent().stream().map(a -> response(a, clan.getOwner().getId())).toList());
    }

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public BankHubLinkResponse createLink(Long callerId, Long clanId, BankHubLinkRequest request) {
        requireEnabled();
        Reservation reservation = write(() -> reserve(callerId, clanId, request));
        try {
            String companyId = reservation.companyId();
            if (companyId == null) {
                SePayCompany company = client.findOrCreateCompany("VietLineage Clan " + clanId);
                if (company == null || company.xid() == null || company.xid().isBlank() || company.xid().length() > 128) {
                    throw BankHubException.unavailable();
                }
                companyId = company.xid();
                String verifiedCompany = companyId;
                write(() -> {
                    ownerLocked(callerId, clanId);
                    BankHubConnection connection = reservationConnection(reservation);
                    connection.setCompanyId(verifiedCompany);
                    return null;
                });
            }
            SePayLinkToken token = client.createLinkToken(companyId, request.purpose(), reservation.providerAccountId());
            if (token == null || token.xid() == null || token.xid().isBlank() || token.xid().length() > 128
                    || token.hostedLinkUrl() == null || !token.hostedLinkUrl().startsWith("https://")) {
                throw BankHubException.unavailable();
            }
            return write(() -> {
                ownerLocked(callerId, clanId);
                BankHubConnection connection = reservationConnection(reservation);
                connection.setLinkTokenXid(token.xid());
                connections.flush();
                return new BankHubLinkResponse(connection.getVersion(), request.purpose(), token.hostedLinkUrl(),
                        connection.getLinkExpiresAt());
            });
        } catch (RuntimeException failure) {
            write(() -> {
                BankHubConnection connection = connections.findById(reservation.connectionId()).orElse(null);
                if (connection != null) {
                    em.lock(connection, LockModeType.PESSIMISTIC_WRITE);
                    em.refresh(connection);
                    if (reservation.requestId().equals(connection.getRequestId())) {
                        clearPending(connection);
                    }
                }
                return null;
            });
            throw failure;
        }
    }

    private Reservation reserve(Long callerId, Long clanId, BankHubLinkRequest request) {
        Clan clan = ownerLocked(callerId, clanId);
        BankHubConnection connection = connections.findByClanId(clanId).orElseGet(() ->
                connections.saveAndFlush(BankHubConnection.builder().clan(clan)
                        .environment(properties.getEnvironment()).build()));
        em.lock(connection, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(connection);
        if (!properties.getEnvironment().equals(connection.getEnvironment())) {
            throw BankHubException.conflict();
        }
        if (connection.getVersion() != request.expectedVersion()) {
            throw DonationException.versionConflict();
        }
        if (connection.getRequestId() != null && connection.getLinkExpiresAt() != null
                && connection.getLinkExpiresAt().isAfter(Instant.now())) {
            throw BankHubException.conflict();
        }
        BankHubAccount account = null;
        if (request.accountId() != null) {
            account = linkedAccounts.findByIdAndClanId(request.accountId(), clanId)
                    .orElseThrow(DonationAuthorization::notFound);
            if (!account.getConnection().getId().equals(connection.getId())) {
                throw BankHubException.conflict();
            }
            if ("REACTIVATE_BANK_ACCOUNT".equals(request.purpose()) && "ACTIVE".equals(account.getState())) {
                throw BankHubException.conflict();
            }
            if ("UNLINK_BANK_ACCOUNT".equals(request.purpose())) {
                // Deny new intake immediately, including while the hosted unlink flow is abandoned or unavailable.
                account.setState("SUSPENDED");
            }
        }
        clearPending(connection);
        connection.setRequestId(UUID.randomUUID().toString());
        connection.setLinkPurpose(request.purpose());
        connection.setPendingActor(em.getReference(User.class, callerId));
        connection.setPendingAccountId(account == null ? null : account.getProviderAccountId());
        connection.setLinkStartedAt(Instant.now());
        connection.setLinkExpiresAt(Instant.now().plusSeconds(SESSION_SECONDS));
        connections.flush();
        return new Reservation(connection.getId(), clanId, connection.getRequestId(), connection.getCompanyId(),
                connection.getPendingAccountId());
    }

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public BankHubAccountResponse refresh(Long callerId, Long clanId, Long accountId, long expectedVersion) {
        requireEnabled();
        AccountScope scope = write(() -> {
            ownerLocked(callerId, clanId);
            BankHubAccount account = linkedAccounts.findByIdAndClanId(accountId, clanId)
                    .orElseThrow(DonationAuthorization::notFound);
            requireEnvironment(account.getEnvironment());
            if (account.getVersion() != expectedVersion) {
                throw DonationException.versionConflict();
            }
            return new AccountScope(account.getId(), account.getProviderAccountId(), account.getConnection().getCompanyId());
        });
        BankHubVerifiedAccount verified = BankHubVerifiedAccount.from(client.getBankAccount(scope.providerAccountId()));
        return write(() -> {
            Clan clan = ownerLocked(callerId, clanId);
            BankHubAccount account = em.find(BankHubAccount.class, scope.id(), LockModeType.PESSIMISTIC_WRITE);
            em.refresh(account);
            if (account.getVersion() != expectedVersion || !sameIdentity(account, verified)
                    || !scope.companyId().equals(verified.companyId())) {
                throw BankHubException.conflict();
            }
            if (!verified.active()) {
                account.setState("INACTIVE");
            }
            // Refresh never grants consent or resurrects an account revoked locally or at the provider.
            account.setVerifiedAt(Instant.now());
            account.setQrAccountNumber(verified.qrAccountNumber());
            account.setQrHolderName(verified.qrHolderName());
            linkedAccounts.flush();
            return response(account, clan.getOwner().getId());
        });
    }

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public void receiveEvent(BankHubEventRequest request) {
        requireEnabled();
        try {
            write(() -> {
                BankHubEvent existing = events.findByEnvironmentAndEventXid(properties.getEnvironment(), request.eventXid()).orElse(null);
                if (existing != null) {
                    requireSameEvent(existing, request);
                    return existing.getId();
                }
                // timestamp(6) must not round an immediately due receipt into the next clock tick.
                return events.saveAndFlush(BankHubEvent.builder().environment(properties.getEnvironment())
                        .eventXid(request.eventXid()).eventType(request.eventType()).providerAccountId(request.bankAccountXid())
                        .linkTokenXid(request.linkTokenXid()).occurredAt(request.occurredAt()).state("RECEIVED")
                        .nextAttemptAt(Instant.now().truncatedTo(ChronoUnit.MICROS)).build()).getId();
            });
        } catch (DataIntegrityViolationException race) {
            write(() -> {
                BankHubEvent existing = events.findByEnvironmentAndEventXid(properties.getEnvironment(), request.eventXid()).orElse(null);
                if (existing == null) {
                    throw race;
                }
                requireSameEvent(existing, request);
                return existing.getId();
            });
        }
        // Webhook acknowledgement follows only the durable commit. Provider HTTP runs in the worker.
    }

    @Override
    @Transactional(propagation = Propagation.NEVER)
    public int retryPendingEvents(int maximum) {
        if (!properties.isEnabled()) {
            return 0;
        }
        int limit = Math.max(1, Math.min(100, maximum));
        var ids = write(() -> events.findByEnvironmentAndStateAndNextAttemptAtLessThanEqualOrderByIdAsc(
                properties.getEnvironment(), "RECEIVED", Instant.now(), PageRequest.of(0, limit))
                .stream().map(BankHubEvent::getId).toList());
        ids.forEach(this::processSafely);
        return ids.size();
    }

    private void processSafely(Long eventId) {
        try {
            EventScope scope = write(() -> {
                BankHubEvent event = events.findById(eventId).orElseThrow();
                if (!"RECEIVED".equals(event.getState())) {
                    return null;
                }
                return new EventScope(event.getProviderAccountId(), event.getEventType());
            });
            if (scope == null) {
                return;
            }
            boolean activates = "BANK_ACCOUNT_LINKED".equals(scope.type()) || "BANK_ACCOUNT_REACTIVATED".equals(scope.type());
            BankHubVerifiedAccount verified = activates
                    ? BankHubVerifiedAccount.from(client.getBankAccount(scope.providerAccountId())) : null;
            write(() -> {
                apply(eventId, verified);
                return null;
            });
        } catch (RuntimeException unavailable) {
            // A durable receipt is acknowledged; a bounded worker retries provider/transaction failures.
            write(() -> {
                BankHubEvent event = em.find(BankHubEvent.class, eventId, LockModeType.PESSIMISTIC_WRITE);
                if (event != null && "RECEIVED".equals(event.getState())) {
                    event.setAttempts(Math.min(1000000, event.getAttempts() + 1));
                    event.setNextAttemptAt(Instant.now().plusSeconds(Math.min(3600, 5L << Math.min(9, event.getAttempts())))
                            .truncatedTo(ChronoUnit.MICROS));
                }
                return null;
            });
        }
    }

    private void apply(Long id, BankHubVerifiedAccount verified) {
        BankHubEvent initial = events.findById(id).orElseThrow();
        BankHubAccount existing = linkedAccounts.findByEnvironmentAndProviderAccountId(initial.getEnvironment(),
                initial.getProviderAccountId()).orElse(null);
        BankHubConnection found = initial.getLinkTokenXid() == null ? null : connections
                .findByEnvironmentAndLinkTokenXid(initial.getEnvironment(), initial.getLinkTokenXid()).orElse(null);
        if (found == null && verified != null) {
            found = connections.findByEnvironmentAndCompanyId(initial.getEnvironment(), verified.companyId()).orElse(null);
        }
        if (found == null && existing != null) {
            found = existing.getConnection();
        }
        if (found == null) {
            finishEvent(id, "IGNORED");
            return;
        }
        Clan clan = lockClan(found.getClan().getId());
        BankHubConnection connection = em.find(BankHubConnection.class, found.getId(), LockModeType.PESSIMISTIC_WRITE);
        em.refresh(connection);
        BankHubEvent event = em.find(BankHubEvent.class, id, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(event);
        if (!"RECEIVED".equals(event.getState())) {
            return;
        }
        if (!properties.getEnvironment().equals(connection.getEnvironment())) {
            event.setState("REJECTED");
            return;
        }
        if (verified != null && events.latestRevocationAt(event.getEnvironment(), event.getProviderAccountId())
                .filter(time -> time >= event.getOccurredAt()).isPresent()) {
            // A revoke may arrive before the first linked event has created the local account row.
            event.setState("IGNORED");
            return;
        }
        if (verified != null && connection.getRequestId() != null && connection.getLinkTokenXid() == null
                && connection.getLinkExpiresAt() != null && connection.getLinkExpiresAt().isAfter(Instant.now())) {
            // A callback can arrive before the create-link HTTP response is committed locally.
            event.setNextAttemptAt(Instant.now().plusSeconds(5).truncatedTo(ChronoUnit.MICROS));
            return;
        }
        if (existing != null) {
            em.lock(existing, LockModeType.PESSIMISTIC_WRITE);
            em.refresh(existing);
            if (!existing.getClan().getId().equals(clan.getId())) {
                event.setState("REJECTED");
                return;
            }
            if (event.getOccurredAt() < existing.getLastEventAt()
                    || verified != null && event.getOccurredAt() == existing.getLastEventAt()
                    && !"ACTIVE".equals(existing.getState())) {
                event.setState("IGNORED");
                return;
            }
        }
        if (verified == null) {
            if (existing != null) {
                existing.setState("BANK_ACCOUNT_UNLINKED".equals(event.getEventType()) ? "UNLINKED" : "INACTIVE");
                existing.setLastEventAt(event.getOccurredAt());
                if (Objects.equals(event.getLinkTokenXid(), connection.getLinkTokenXid())) {
                    clearPending(connection);
                }
            }
            event.setState(existing == null ? "IGNORED" : "APPLIED");
            return;
        }
        User actor = connection.getPendingActor();
        boolean correlated = connection.getLinkTokenXid() != null
                && connection.getLinkTokenXid().equals(event.getLinkTokenXid())
                && connection.getRequestId() != null && connection.getLinkStartedAt() != null
                && connection.getLinkExpiresAt() != null
                && event.getOccurredAt() >= connection.getLinkStartedAt().getEpochSecond()
                && event.getOccurredAt() <= connection.getLinkExpiresAt().getEpochSecond()
                && actor != null && actor.getStatus() == UserStatus.ACTIVE && clan.getOwner() != null
                && actor.getId().equals(clan.getOwner().getId())
                && (connection.getPendingAccountId() == null || connection.getPendingAccountId().equals(verified.xid()))
                && ("BANK_ACCOUNT_LINKED".equals(event.getEventType()) && "LINK_BANK_ACCOUNT".equals(connection.getLinkPurpose())
                || "BANK_ACCOUNT_REACTIVATED".equals(event.getEventType()) && "REACTIVATE_BANK_ACCOUNT".equals(connection.getLinkPurpose()));
        if (!correlated || !verified.xid().equals(event.getProviderAccountId())
                || !verified.companyId().equals(connection.getCompanyId())
                || existing != null && !sameIdentity(existing, verified)) {
            event.setState("REJECTED");
            return;
        }
        if (!verified.active()) {
            if (existing != null) {
                existing.setState("INACTIVE");
            }
            event.setNextAttemptAt(Instant.now().plusSeconds(30).truncatedTo(ChronoUnit.MICROS));
            return;
        }
        if (existing == null) {
            FundAccount fund = createVerifiedFund(clan, actor, verified);
            existing = linkedAccounts.save(BankHubAccount.builder().connection(connection).clan(clan)
                    .environment(connection.getEnvironment()).providerAccountId(verified.xid())
                    .bankCode(verified.bankCode()).accountNumber(verified.accountNumber()).holderName(verified.holderName())
                    .fundAccount(fund).state("ACTIVE").build());
        }
        existing.setState("ACTIVE");
        existing.setAuthorizedBy(actor);
        existing.setVerifiedAt(Instant.now());
        existing.setQrAccountNumber(verified.qrAccountNumber());
        existing.setQrHolderName(verified.qrHolderName());
        existing.setLastEventAt(event.getOccurredAt());
        connection.setAuthorizedBy(actor);
        clearPending(connection);
        event.setState("APPLIED");
    }

    private FundAccount createVerifiedFund(Clan clan, User actor, BankHubVerifiedAccount verified) {
        FundAccountIdentity identity = identities.findByBankSourceAndAccountNumber(verified.bankCode(), verified.accountNumber())
                .orElseGet(() -> identities.saveAndFlush(FundAccountIdentity.builder().bankSource(verified.bankCode())
                        .accountNumber(verified.accountNumber()).build()));
        FundAccount fund = funds.saveAndFlush(FundAccount.builder().clan(clan).createdBy(actor).identity(identity).enabled(true).build());
        snapshots.saveAndFlush(FundAccountVersion.builder().fundAccount(fund).clan(clan).configVersion(fund.getVersion())
                .recordedBy(actor).holderName(verified.holderName()).build());
        return fund;
    }

    private void finishEvent(Long id, String state) {
        BankHubEvent event = em.find(BankHubEvent.class, id, LockModeType.PESSIMISTIC_WRITE);
        em.refresh(event);
        if ("RECEIVED".equals(event.getState())) {
            event.setState(state);
        }
    }

    private boolean sameIdentity(BankHubAccount account, BankHubVerifiedAccount verified) {
        return account.getProviderAccountId().equals(verified.xid()) && account.getBankCode().equals(verified.bankCode())
                && account.getAccountNumber().equals(verified.accountNumber()) && account.getHolderName().equals(verified.holderName());
    }

    private void requireSameEvent(BankHubEvent event, BankHubEventRequest request) {
        if (!event.getEventType().equals(request.eventType()) || !event.getProviderAccountId().equals(request.bankAccountXid())
                || !Objects.equals(event.getLinkTokenXid(), request.linkTokenXid()) || event.getOccurredAt() != request.occurredAt()) {
            throw BankHubException.conflict();
        }
    }

    private Clan ownerLocked(Long callerId, Long clanId) {
        User caller = auth.caller(callerId);
        Clan clan = lockClan(clanId);
        if (clan.getOwner() == null || !caller.getId().equals(clan.getOwner().getId())) {
            throw new AccessDeniedException("Donation management is unavailable for this account");
        }
        return clan;
    }

    private Clan lockClan(Long clanId) {
        DonationAuthorization.requireId(clanId);
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_WRITE);
        if (clan == null) {
            throw DonationAuthorization.notFound();
        }
        em.refresh(clan);
        return clan;
    }

    private BankHubConnection reservationConnection(Reservation reservation) {
        BankHubConnection connection = em.find(BankHubConnection.class, reservation.connectionId(), LockModeType.PESSIMISTIC_WRITE);
        em.refresh(connection);
        if (!reservation.requestId().equals(connection.getRequestId()) || connection.getLinkExpiresAt() == null
                || !connection.getLinkExpiresAt().isAfter(Instant.now())) {
            throw BankHubException.conflict();
        }
        return connection;
    }

    private void clearPending(BankHubConnection connection) {
        connection.setRequestId(null);
        connection.setLinkTokenXid(null);
        connection.setLinkPurpose(null);
        connection.setPendingAccountId(null);
        connection.setPendingActor(null);
        connection.setLinkStartedAt(null);
        connection.setLinkExpiresAt(null);
    }

    private BankHubAccountResponse response(BankHubAccount account, Long ownerId) {
        String number = account.getAccountNumber();
        String masked = "****" + number.substring(Math.max(0, number.length() - 4));
        boolean authorized = account.getAuthorizedBy() != null && account.getAuthorizedBy().getId().equals(ownerId)
                && properties.getEnvironment().equals(account.getEnvironment());
        return new BankHubAccountResponse(account.getId(), account.getVersion(), account.getFundAccount().getId(),
                account.getBankCode(), masked, account.getHolderName(), account.getState(), authorized, account.getVerifiedAt());
    }

    private void requireEnabled() {
        if (!properties.isEnabled()) {
            throw BankHubException.unavailable();
        }
    }

    private void requireEnvironment(String environment) {
        if (!properties.getEnvironment().equals(environment)) {
            throw BankHubException.conflict();
        }
    }

    private <T> T write(Supplier<T> work) {
        return new TransactionTemplate(transactions).execute(status -> work.get());
    }

    private record Reservation(Long connectionId, Long clanId, String requestId, String companyId, String providerAccountId) {
    }

    private record AccountScope(Long id, String providerAccountId, String companyId) {
    }

    private record EventScope(String providerAccountId, String type) {
    }
}
