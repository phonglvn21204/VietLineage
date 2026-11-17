package com.company.project.module.event.service.impl;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.dto.request.GenerateAnniversaryRequest;
import com.company.project.module.event.dto.response.AnniversaryPreviewResponse;
import com.company.project.module.event.dto.response.EventResponse;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.exception.EventException;
import com.company.project.module.event.mapper.EventMapper;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.service.AnniversaryService;
import com.company.project.module.event.support.AnniversaryCalculator;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.event.support.EventResponsibility;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.repository.FamilyTreeRepository;
import com.company.project.module.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
class AnniversaryServiceImpl implements AnniversaryService {
    private final EventAuthorization auth;
    private final FamilyTreeRepository trees;
    private final FamilyMemberRepository members;
    private final EventRepository events;
    private final EventMapper mapper;
    private final EventResponsibility responsibility;

    @Override
    public AnniversaryPreviewResponse preview(Long callerId, Long clanId, Long memberId, int year) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireWrite(caller, clan);
        FamilyMember member = member(clanId, memberId, false);
        return preview(member, year);
    }

    @Override
    @Transactional
    public List<EventResponse> generate(Long callerId, Long clanId, Long memberId, GenerateAnniversaryRequest request) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireWrite(caller, clan);
        FamilyMember member = member(clanId, memberId, true);
        if (member.getVersion() != request.expectedMemberVersion()
                || member.getFamilyTree().getVersion() != request.expectedTreeVersion()) {
            throw EventException.versionConflict();
        }
        AnniversaryPreviewResponse preview = preview(member, request.year());
        if (!preview.status().equals("READY")) {
            throw EventException.stateConflict();
        }
        // The tree lock serializes materialization with merge, erasure and other generators.
        List<EventResponse> result = new ArrayList<>();
        for (var occurrence : preview.occurrences()) {
            String key = "anniversary:" + memberId + ":" + request.year() + ":" + occurrence.leapMonth();
            List<Long> slot = events.findOccurrenceIds(key, memberId, request.year(), occurrence.leapMonth());
            if (slot.size() > 1) {
                throw EventException.stateConflict();
            }
            Event event;
            if (!slot.isEmpty()) {
                event = events.findOneByIdAndClanId(slot.get(0), clanId).orElseThrow(EventAuthorization::notFound);
                if (event.getRelatedMember() == null || !memberId.equals(event.getRelatedMember().getId())
                        || !Objects.equals(event.getStartTime(), occurrence.solarDate().atTime(request.time()))
                        || !Objects.equals(event.getName(), request.name()) || event.getType() != EventType.MEMORIAL
                        || !Objects.equals(event.getResponsibleUser() == null ? null : event.getResponsibleUser().getId(), request.responsibleUserId())) {
                    throw EventException.stateConflict();
                }
            } else {
                event = Event.builder().clan(clan).organizer(caller).relatedMember(member)
                        .responsibleUser(responsibility.resolve(clan, request.responsibleUserId(), null))
                        .name(request.name()).type(EventType.MEMORIAL)
                        .startTime(occurrence.solarDate().atTime(request.time()))
                        .occurrenceKey(key)
                        .occurrenceYear(request.year()).occurrenceLeapMonth(occurrence.leapMonth()).build();
                events.saveAndFlush(event);
            }
            result.add(mapper.toResponse(event));
        }
        return List.copyOf(result);
    }

    private FamilyMember member(Long clanId, Long memberId, boolean lock) {
        EventAuthorization.requireId(memberId);
        Long treeId = members.findTreeId(memberId).orElseThrow(EventAuthorization::notFound);
        FamilyTree tree = (lock ? trees.findOneById(treeId) : trees.findById(treeId))
                .orElseThrow(EventAuthorization::notFound);
        if (!tree.getClan().getId().equals(clanId)) {
            throw EventAuthorization.notFound();
        }
        FamilyMember member = members.findByIdAndFamilyTreeId(memberId, treeId).orElseThrow(EventAuthorization::notFound);
        if (member.isErasurePending() || member.isDirectIdentifiersRemoved()) {
            throw EventException.privacyHold();
        }
        if (member.isArchived() || member.getMergedInto() != null) {
            throw EventException.invalidReference();
        }
        return member;
    }

    private AnniversaryPreviewResponse preview(FamilyMember member, int year) {
        if (year < 1900 || year > 2098) {
            throw EventException.invalidRequest();
        }
        FamilyTree tree = member.getFamilyTree();
        if (member.getLifeStatus() == LifeStatus.ALIVE) {
            return new AnniversaryPreviewResponse(member.getId(), year, tree.getVersion(), member.getVersion(),
                    "NOT_SCHEDULED", "ALIVE_PROFILE_NOT_ELIGIBLE", List.of());
        }
        var calculated = AnniversaryCalculator.calculate(member.getDeathAnniversary(), year,
                tree.getAnniversaryLeapPolicy(), tree.getAnniversaryDay30Policy());
        return new AnniversaryPreviewResponse(member.getId(), year, tree.getVersion(), member.getVersion(),
                calculated.occurrences().isEmpty() ? "NOT_SCHEDULED" : "READY",
                calculated.reason(), calculated.occurrences());
    }
}
