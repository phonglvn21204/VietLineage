package com.company.project.module.donation.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.request.FundAccountRequest;
import com.company.project.module.donation.dto.response.FundAccountResponse;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountIdentity;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.mapper.DonationConfigurationMapper;
import com.company.project.module.donation.repository.FundAccountIdentityRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.donation.repository.FundAccountVersionRepository;
import com.company.project.module.donation.service.FundAccountService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.company.project.module.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class FundAccountServiceImpl implements FundAccountService {
    private final DonationAuthorization auth;
    private final DonationConfigurationLocks locks;
    private final FundAccountRepository accounts;
    private final FundAccountIdentityRepository identities;
    private final FundAccountVersionRepository snapshots;
    private final DonationConfigurationMapper mapper;

    @Override
    @Transactional
    public FundAccountResponse create(Long callerId, Long clanId, FundAccountRequest r) {
        User caller = auth.caller(callerId);
        Clan clan = auth.owner(caller, clanId);
        FundAccountIdentity identity = identities.findByBankSourceAndAccountNumber(r.bankSource(), r.accountNumber())
                .orElseGet(() -> identities.saveAndFlush(FundAccountIdentity.builder()
                        .bankSource(r.bankSource()).accountNumber(r.accountNumber()).build()));
        FundAccount account = accounts.saveAndFlush(FundAccount.builder().clan(clan).identity(identity)
                .createdBy(caller).enabled(Boolean.TRUE.equals(r.enabled())).build());
        return mapper.account(account, snapshot(account, caller, r.holderName()));
    }

    @Override
    @Transactional
    public FundAccountResponse update(Long callerId, Long clanId, Long id, FundAccountRequest r) {
        User caller = auth.caller(callerId);
        auth.owner(caller, clanId);
        DonationAuthorization.requireId(id);
        if (!accounts.existsByIdAndClanId(id, clanId)) {
            throw DonationAuthorization.notFound();
        }
        FundAccount account = locks.account(clanId, id);
        if (account.getVersion() != r.expectedVersion()) {
            throw DonationException.versionConflict();
        }
        String holder = r.holderName() == null ? latest(id).getHolderName() : r.holderName();
        if (r.enabled() != null) {
            account.setEnabled(r.enabled());
        }
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        account.setUpdatedAt(now.equals(account.getUpdatedAt()) ? now.plusNanos(1000) : now);
        accounts.flush();
        return mapper.account(account, snapshot(account, caller, holder));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<FundAccountResponse> list(Long callerId, Long clanId, DonationListRequest r) {
        auth.owner(auth.caller(callerId), clanId);
        var page = accounts.findByClanId(clanId, PageRequest.of(r.page(), r.size(),
                Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
        return PageResponse.from(page, page.getContent().stream().map(a -> mapper.account(a, latest(a.getId()))).toList());
    }

    private FundAccountVersion latest(Long id) {
        return snapshots.findFirstByFundAccountIdOrderByConfigVersionDesc(id)
                .orElseThrow(DonationException::stateConflict);
    }

    private FundAccountVersion snapshot(FundAccount account, User actor, String holder) {
        return snapshots.saveAndFlush(FundAccountVersion.builder().fundAccount(account).clan(account.getClan())
                .configVersion(account.getVersion()).holderName(holder).recordedBy(actor).build());
    }
}
