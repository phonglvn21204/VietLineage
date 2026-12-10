package com.company.project.module.event.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.dto.request.AnniversaryDirectoryRequest;
import com.company.project.module.event.dto.response.AnniversaryDirectoryResponse;
import com.company.project.module.event.dto.response.AnniversaryPreviewResponse.Occurrence;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.service.AnniversaryDirectoryService;
import com.company.project.module.event.support.AnniversaryCalculator;
import com.company.project.module.event.support.EventAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.user.entity.User;
import jakarta.persistence.criteria.JoinType;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

@Service
@RequiredArgsConstructor
class AnniversaryDirectoryServiceImpl implements AnniversaryDirectoryService {
    private final EventAuthorization auth;
    private final FamilyMemberRepository members;
    private final EventRepository events;

    private record Row(FamilyMember member, int occurrenceYear, Occurrence occurrence) {
        String key() {
            return "anniversary:" + member.getId() + ":" + occurrenceYear + ":" + occurrence.leapMonth();
        }
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<AnniversaryDirectoryResponse> list(
            Long callerId, Long clanId, AnniversaryDirectoryRequest request) {
        User caller = auth.caller(callerId);
        Clan clan = auth.clan(clanId);
        auth.requireRead(caller, clan);
        boolean owner = auth.isOwner(caller, clan);
        boolean manager = auth.canManageEvents(caller, clan);
        // The directory must not widen profile ACLs merely because someone can manage events.
        Specification<FamilyMember> visible = (root, query, cb) -> {
            if (query != null && Long.class != query.getResultType() && long.class != query.getResultType()) {
                root.fetch("familyTree", JoinType.INNER);
            }
            return cb.and(
                    cb.equal(root.get("familyTree").get("clan").get("id"), clanId),
                    cb.equal(root.get("lifeStatus"), LifeStatus.DECEASED),
                    cb.isFalse(root.get("archived")),
                    cb.isFalse(root.get("erasurePending")),
                    cb.isFalse(root.get("directIdentifiersRemoved")),
                    cb.isNull(root.get("mergedInto")),
                    cb.isNull(root.get("importedToTreeId")),
                    cb.isNotNull(root.get("deathAnniversary").get("month")),
                    owner ? cb.conjunction() : cb.equal(root.get("visibility"), GenealogyVisibility.MEMBERS_ONLY));
        };
        String search = VietnameseNameNormalizer.search(request.search());
        List<Row> rows = new ArrayList<>();
        for (FamilyMember member : members.findAll(visible)) {
            if (!search.isEmpty() && !VietnameseNameNormalizer.search(member.getFullName()).contains(search)) {
                continue;
            }
            GenealogyDate source = member.getDeathAnniversary();
            if (source == null) {
                continue;
            }
            // Lunar dates early in a solar year may belong to the previous lunar anniversary year.
            if (source.getCalendar() == GenealogyCalendar.LUNAR && request.year() > 1900) {
                addRows(rows, member, request.year() - 1, request);
            }
            addRows(rows, member, request.year(), request);
        }
        rows.sort(Comparator.comparing((Row row) -> row.occurrence().solarDate())
                .thenComparing(row -> row.member().getId())
                .thenComparingInt(Row::occurrenceYear)
                .thenComparing(row -> row.occurrence().leapMonth()));
        int start = Math.min(request.page() * request.size(), rows.size());
        int end = start + Math.min(request.size(), rows.size() - start);
        List<Row> pageSlice = rows.subList(start, end);
        Map<String, Event> visibleEventsBySlot = loadVisibleEvents(pageSlice, clanId, manager);
        List<AnniversaryDirectoryResponse> content = pageSlice.stream()
                .map(row -> response(row, visibleEventsBySlot.get(row.key())))
                .toList();
        return PageResponse.from(new PageImpl<>(content, PageRequest.of(request.page(), request.size()), rows.size()));
    }

    private void addRows(List<Row> rows, FamilyMember member, int year, AnniversaryDirectoryRequest request) {
        FamilyTree tree = member.getFamilyTree();
        var result = AnniversaryCalculator.calculate(member.getDeathAnniversary(), year,
                tree.getAnniversaryLeapPolicy(), tree.getAnniversaryDay30Policy());
        for (Occurrence occurrence : result.occurrences()) {
            if (request.includes(occurrence.solarDate())) {
                rows.add(new Row(member, year, occurrence));
            }
        }
    }

    private Map<String, Event> loadVisibleEvents(List<Row> slice, Long clanId, boolean manager) {
        if (slice.isEmpty()) {
            return Map.of();
        }
        Set<String> keys = new HashSet<>();
        Set<Long> memberIds = new HashSet<>();
        for (Row row : slice) {
            keys.add(row.key());
            memberIds.add(row.member().getId());
        }
        List<Event> candidates = events.findOccurrenceCandidates(clanId, keys, memberIds);
        Map<String, Event> result = new HashMap<>();
        for (Event candidate : candidates) {
            if (!isVisible(candidate, clanId, manager)) {
                continue;
            }
            if (candidate.getOccurrenceKey() != null && keys.contains(candidate.getOccurrenceKey())) {
                result.putIfAbsent(candidate.getOccurrenceKey(), candidate);
            }
            if (candidate.getRelatedMember() != null
                    && candidate.getOccurrenceYear() != null
                    && candidate.getOccurrenceLeapMonth() != null) {
                String slotKey = "anniversary:" + candidate.getRelatedMember().getId()
                        + ":" + candidate.getOccurrenceYear() + ":" + candidate.getOccurrenceLeapMonth();
                if (keys.contains(slotKey)) {
                    result.putIfAbsent(slotKey, candidate);
                }
            }
        }
        return result;
    }

    private boolean isVisible(Event event, Long clanId, boolean manager) {
        if (event.getClan() == null || !clanId.equals(event.getClan().getId())) {
            return false;
        }
        if (!manager && event.getStatus() != EventStatus.PUBLISHED && event.getStatus() != EventStatus.CANCELLED) {
            return false;
        }
        FamilyMember related = event.getRelatedMember();
        if (related != null) {
            if (related.getFamilyTree() == null
                    || related.getFamilyTree().getClan() == null
                    || !clanId.equals(related.getFamilyTree().getClan().getId())
                    || related.isErasurePending()
                    || related.isDirectIdentifiersRemoved()) {
                return false;
            }
            if (!manager && (related.getVisibility() != GenealogyVisibility.MEMBERS_ONLY
                    || related.isArchived()
                    || related.getMergedInto() != null)) {
                return false;
            }
        }
        Location location = event.getLocation();
        if (location != null) {
            if (location.getClan() == null || !clanId.equals(location.getClan().getId())) {
                return false;
            }
            if (!manager
                    && location.getVisibility() != LocationVisibility.PUBLIC
                    && location.getVisibility() != LocationVisibility.MEMBERS_ONLY) {
                return false;
            }
        }
        return true;
    }

    private AnniversaryDirectoryResponse response(Row row, Event visible) {
        FamilyMember member = row.member();
        Occurrence occurrence = row.occurrence();
        GenealogyDate source = member.getDeathAnniversary();
        return new AnniversaryDirectoryResponse(member.getId(), member.getFamilyTree().getId(), member.getFullName(),
                member.getAvatarUrl(), source.getCalendar(), source.getMonth(), source.getDay(), source.getLeapMonth(),
                row.occurrenceYear(), occurrence.solarDate(), occurrence.leapMonth(), occurrence.dayAdjusted(),
                visible != null ? "CREATED" : "NOT_VISIBLE_OR_NOT_CREATED",
                visible == null ? null : visible.getId(), visible == null ? null : visible.getStatus());
    }
}
