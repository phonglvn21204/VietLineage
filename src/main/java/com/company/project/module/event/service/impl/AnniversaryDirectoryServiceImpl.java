package com.company.project.module.event.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.dto.request.AnniversaryDirectoryRequest;
import com.company.project.module.event.dto.response.AnniversaryDirectoryResponse;
import com.company.project.module.event.dto.response.AnniversaryPreviewResponse.Occurrence;
import com.company.project.module.event.entity.Event;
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
import com.company.project.module.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
@RequiredArgsConstructor
class AnniversaryDirectoryServiceImpl implements AnniversaryDirectoryService {
    private final EventAuthorization auth;
    private final FamilyMemberRepository members;
    private final EventRepository events;

    private record Row(FamilyMember member, int occurrenceYear, Occurrence occurrence) {}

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
        Specification<FamilyMember> visible = (root, query, cb) -> cb.and(
                cb.equal(root.get("familyTree").get("clan").get("id"), clanId),
                cb.equal(root.get("lifeStatus"), LifeStatus.DECEASED),
                cb.isFalse(root.get("archived")),
                cb.isFalse(root.get("erasurePending")),
                cb.isFalse(root.get("directIdentifiersRemoved")),
                cb.isNull(root.get("mergedInto")),
                cb.isNull(root.get("importedToTreeId")),
                cb.isNotNull(root.get("deathAnniversary").get("month")),
                owner ? cb.conjunction() : cb.equal(root.get("visibility"), GenealogyVisibility.MEMBERS_ONLY));
        String search = VietnameseNameNormalizer.search(request.search());
        List<Row> rows = new ArrayList<>();
        for (FamilyMember member : members.findAll(visible)) {
            if (!VietnameseNameNormalizer.search(member.getFullName()).contains(search)) {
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
        List<AnniversaryDirectoryResponse> content = rows.subList(start, end).stream()
                .map(row -> response(row, clanId, manager)).toList();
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

    private AnniversaryDirectoryResponse response(Row row, Long clanId, boolean manager) {
        FamilyMember member = row.member();
        Occurrence occurrence = row.occurrence();
        GenealogyDate source = member.getDeathAnniversary();
        String key = "anniversary:" + member.getId() + ":" + row.occurrenceYear() + ":" + occurrence.leapMonth();
        Event visible = null;
        for (Long eventId : events.findOccurrenceIds(key, member.getId(), row.occurrenceYear(), occurrence.leapMonth())) {
            Event candidate = events.findVisibleById(clanId, eventId, manager).orElse(null);
            if (candidate != null) {
                visible = candidate;
                break;
            }
        }
        return new AnniversaryDirectoryResponse(member.getId(), member.getFamilyTree().getId(), member.getFullName(),
                member.getAvatarUrl(), source.getCalendar(), source.getMonth(), source.getDay(), source.getLeapMonth(),
                row.occurrenceYear(), occurrence.solarDate(), occurrence.leapMonth(), occurrence.dayAdjusted(),
                visible != null ? "CREATED" : "NOT_VISIBLE_OR_NOT_CREATED",
                visible == null ? null : visible.getId(), visible == null ? null : visible.getStatus());
    }
}
