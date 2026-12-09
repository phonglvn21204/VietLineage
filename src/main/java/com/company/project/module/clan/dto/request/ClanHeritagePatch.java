package com.company.project.module.clan.dto.request;

import com.company.project.module.familytree.entity.GenealogyDate;
import java.util.List;
import java.util.Set;

public record ClanHeritagePatch(long expectedVersion, String originHistory, String ancestralHomeland,
        Long founderMemberId, String founderNote, GenealogyDate ancestralAnniversary, String sourceNote,
        List<Long> templeLocationIds, List<Long> tombLocationIds, Set<String> providedFields) {
    public boolean has(String field) {
        return providedFields.contains(field);
    }
}
