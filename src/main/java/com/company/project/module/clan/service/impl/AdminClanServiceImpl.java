package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.response.PageResponse;
import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.clan.dto.response.AdminClanResponse;
import com.company.project.module.clan.dto.response.AdminClanSummaryResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.AdminClanService;
import jakarta.persistence.EntityManager;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
// The admin gate holds a user-row lock, which PostgreSQL forbids in read-only transactions.
@Transactional
public class AdminClanServiceImpl implements AdminClanService {
    private final PlatformAdminAccess access;
    private final ClanRepository clans;
    private final EntityManager em;

    @Override
    public PageResponse<AdminClanSummaryResponse> clans(int page, int size, String name) {
        access.require();
        PlatformAdminPage.validate(page, size, name);
        String nameFilter = name == null || name.isBlank() ? null : name;
        var rows = clans.searchForAdministration(nameFilter,
                PageRequest.of(page, size, Sort.by("id").descending()));
        var activeMembers = activeMemberCounts(rows.getContent());
        return PageResponse.from(rows, rows.getContent().stream()
                .map(clan -> new AdminClanSummaryResponse(clan.getId(), clan.getCode(), clan.getName(),
                        clan.getOwner() == null ? null : clan.getOwner().getId(),
                        activeMembers.getOrDefault(clan.getId(), 0L), clan.getCreatedAt()))
                .toList());
    }

    @Override
    public AdminClanResponse clan(Long id) {
        access.require();
        Clan clan = clans.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", id));
        Map<String, Long> memberCounts = new LinkedHashMap<>();
        for (var status : MembershipStatus.values()) {
            memberCounts.put(status.name(), memberCount(clan.getId(), status));
        }
        Long trees = em.createQuery("select count(t) from FamilyTree t where t.clan.id = :id", Long.class)
                .setParameter("id", id).getSingleResult();
        return new AdminClanResponse(clan.getId(), clan.getCode(), clan.getName(), clan.getDescription(),
                clan.getOwner() == null ? null : clan.getOwner().getId(), clan.getCreatedAt(),
                memberCounts, trees);
    }

    private Map<Long, Long> activeMemberCounts(java.util.List<Clan> pageRows) {
        if (pageRows.isEmpty()) {
            return Map.of();
        }
        var ids = pageRows.stream().map(Clan::getId).toList();
        var rows = em.createQuery("""
                select m.clan.id, count(m) from ClanMembership m
                where m.status = :status and m.clan.id in :ids group by m.clan.id
                """, Object[].class).setParameter("status", MembershipStatus.ACTIVE).setParameter("ids", ids)
                .getResultList();
        Map<Long, Long> counts = new LinkedHashMap<>();
        for (Object[] row : rows) {
            counts.put((Long) row[0], (Long) row[1]);
        }
        return counts;
    }

    private long memberCount(Long clanId, MembershipStatus status) {
        return em.createQuery("select count(m) from ClanMembership m where m.clan.id = :id and m.status = :status",
                        Long.class).setParameter("id", clanId).setParameter("status", status)
                .getSingleResult();
    }

    /** Shared bounds used by platform-admin list endpoints in this module. */
    static final class PlatformAdminPage {
        private PlatformAdminPage() {
        }

        static void validate(int page, int size, String filter) {
            if (page < 0 || size < 1 || size > 100 || (long) page * size > 100000) {
                throw new com.company.project.common.exception.ValidationException("Invalid admin clan request");
            }
            if (filter != null && (filter.isBlank() || filter.length() > 255)) {
                throw new com.company.project.common.exception.ValidationException("Invalid admin clan request");
            }
        }
    }
}
