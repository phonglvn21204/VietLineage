package com.company.project.module.donation.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.donation.dto.request.CampaignCommandRequest;
import com.company.project.module.donation.dto.request.CampaignRequest;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.DonationCampaignResponse;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.entity.FundAccount;
import com.company.project.module.donation.entity.FundAccountVersion;
import com.company.project.module.donation.enums.DonationCampaignStatus;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.mapper.DonationConfigurationMapper;
import com.company.project.module.donation.model.CampaignValues;
import com.company.project.module.donation.model.DonationWindow;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.FundAccountVersionRepository;
import com.company.project.module.donation.service.DonationCampaignService;
import com.company.project.module.donation.support.DonationAuthorization;
import com.company.project.module.donation.support.DonationCampaignLifecycle;
import com.company.project.module.donation.support.DonationConfigurationLocks;
import com.company.project.module.donation.support.DonationNoticeWriter;
import com.company.project.module.event.entity.Event;
import com.company.project.module.user.entity.User;
import com.company.project.module.eventfinance.support.EventFinanceGate;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Set;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class DonationCampaignServiceImpl implements DonationCampaignService {
    private final DonationAuthorization auth;
    private final DonationConfigurationLocks locks;
    private final DonationCampaignRepository campaigns;
    private final FundAccountVersionRepository snapshots;
    private final DonationConfigurationMapper mapper;
    private final DonationNoticeWriter noticeWriter;
    private final EventFinanceGate finance;

    @Override
    @Transactional
    public DonationCampaignResponse create(Long callerId, Long clanId, CampaignRequest r) {
        User caller = auth.caller(callerId);
        Clan clan = auth.owner(caller, clanId);
        CampaignValues values = CampaignValues.create(r);
        locks.lockEvents(clanId, null, r.eventId());
        DonationCampaign campaign = DonationCampaign.builder().clan(clan)
                .event(locks.attachEvent(clanId, r.eventId(), false)).build();
        if (r.fundAccountId() != null) {
            campaign.setFundAccountVersion(selectSnapshot(clanId, r.fundAccountId(), r.expectedFundAccountVersion()));
        }
        apply(campaign, values);
        return mapper.campaign(campaigns.saveAndFlush(campaign));
    }

    @Override
    @Transactional
    public DonationCampaignResponse update(Long callerId, Long clanId, Long id, CampaignRequest r) {
        auth.owner(auth.caller(callerId), clanId);
        DonationCampaign c = locks.campaign(clanId, id, r.expectedVersion(), r.eventId(), r.fundAccountId());
        if (c.getStatus() != DonationCampaignStatus.DRAFT
                && (!Set.of("expectedVersion", "supportContact").containsAll(r.provided())
                || r.supportContact() == null || c.getStatus() == DonationCampaignStatus.CANCELLED)) {
            throw DonationException.stateConflict();
        }
        CampaignValues values = CampaignValues.merge(c, r);
        Long eventId = r.provided().contains("eventId") ? r.eventId() : c.getEvent() == null ? null : c.getEvent().getId();
        Event event = locks.attachEvent(clanId, eventId, false);
        FundAccountVersion snapshot = c.getFundAccountVersion();
        if (r.provided().contains("fundAccountId")) {
            snapshot = r.fundAccountId() == null ? null
                    : selectSnapshot(clanId, r.fundAccountId(), r.expectedFundAccountVersion());
        }
        // Native lock queries can auto-flush. Resolve every reference before making the entity dirty.
        c.setEvent(event);
        c.setFundAccountVersion(snapshot);
        apply(c, values);
        touch(c);
        campaigns.flush();
        return mapper.campaign(c);
    }

    @Override
    @Transactional
    public DonationCampaignResponse command(Long callerId, Long clanId, Long id,
            CampaignCommandRequest r, DonationCampaignStatus target) {
        User caller = auth.caller(callerId);
        auth.owner(caller, clanId);
        boolean stopping = target == DonationCampaignStatus.CLOSED || target == DonationCampaignStatus.CANCELLED;
        DonationCampaign c = stopping ? locks.stopCampaign(clanId, id, r.expectedVersion())
                : locks.campaign(clanId, id, r.expectedVersion(), null, null);
        DonationCampaignLifecycle.transition(c.getStatus(), target);
        LocalDateTime now = LocalDateTime.ofInstant(Instant.now(), DonationWindow.BUSINESS_ZONE);
        if (target == DonationCampaignStatus.OPEN) {
            new CampaignValues(c.getName(), c.getPurpose(), c.getCancellationRules(), c.getSupportContact(),
                    c.getTargetAmount(), c.getOpensAt(), c.getClosesAt()).requireOpen();
            if (c.getClosesAt() != null && !now.isBefore(c.getClosesAt())) {
                throw DonationException.stateConflict();
            }
            FundAccountVersion snapshot = c.getFundAccountVersion();
            if (snapshot == null) {
                throw DonationException.invalidRequest();
            }
            FundAccount account = locks.account(clanId, snapshot.getFundAccount().getId());
            if (!account.isEnabled() || account.getVersion() != snapshot.getConfigVersion()) {
                throw DonationException.stateConflict();
            }
            locks.attachEvent(clanId, c.getEvent() == null ? null : c.getEvent().getId(), true);
            finance.beforeOpen(c);
            c.setOpenedAt(now);
            c.setOpenedBy(caller);
        } else if (target == DonationCampaignStatus.CLOSED) {
            c.setClosedAt(now);
            c.setClosedBy(caller);
        } else if (target == DonationCampaignStatus.CANCELLED) {
            if (r.reason() == null) {
                throw DonationException.invalidRequest();
            }
            c.setCancelledAt(now);
            c.setCancelledBy(caller);
            c.setCancelReason(r.reason());
        } else {
            throw DonationException.stateConflict();
        }
        c.setStatus(target);
        campaigns.flush();
        if (target == DonationCampaignStatus.OPEN) {
            noticeWriter.opened(c);
        } else if (target == DonationCampaignStatus.CANCELLED) {
            noticeWriter.cancelled(c);
        }
        return stopping ? mapper.stopped(c) : mapper.campaign(c);
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public DonationCampaignResponse detail(Long callerId, Long clanId, Long id) {
        User caller = auth.caller(callerId);
        Clan clan = auth.reader(caller, clanId);
        DonationAuthorization.requireId(id);
        return mapper.campaign(campaigns.findVisibleById(clanId, id, auth.isOwner(caller, clan))
                .orElseThrow(DonationAuthorization::notFound));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<DonationCampaignResponse> list(Long callerId, Long clanId, DonationListRequest r) {
        User caller = auth.caller(callerId);
        Clan clan = auth.reader(caller, clanId);
        var page = campaigns.findVisible(clanId, auth.isOwner(caller, clan), r);
        return PageResponse.from(page, page.getContent().stream().map(mapper::campaign).toList());
    }

    private FundAccountVersion selectSnapshot(Long clanId, Long id, long version) {
        FundAccount account = locks.account(clanId, id);
        if (account.getVersion() != version) {
            throw DonationException.versionConflict();
        }
        return snapshots.findFirstByFundAccountIdOrderByConfigVersionDesc(id)
                .filter(s -> s.getConfigVersion() == version).orElseThrow(DonationException::stateConflict);
    }

    private void touch(DonationCampaign c) {
        LocalDateTime now = LocalDateTime.now(ZoneOffset.UTC);
        c.setUpdatedAt(now.equals(c.getUpdatedAt()) ? now.plusNanos(1000) : now);
    }

    private void apply(DonationCampaign c, CampaignValues v) {
        c.setName(v.name());
        c.setPurpose(v.purpose());
        c.setCancellationRules(v.cancellationRules());
        c.setSupportContact(v.supportContact());
        c.setTargetAmount(v.targetAmount());
        c.setOpensAt(v.opensAt());
        c.setClosesAt(v.closesAt());
    }
}
