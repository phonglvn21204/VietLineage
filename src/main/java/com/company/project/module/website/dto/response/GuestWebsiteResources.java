package com.company.project.module.website.dto.response;

import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.LifeStatus;
import java.util.List;
import java.time.LocalDateTime;
import java.time.LocalDate;

public final class GuestWebsiteResources {
    private GuestWebsiteResources() {}

    public record Event(Long id, String name, String description, String type,
            LocalDateTime startTime, LocalDateTime endTime, String timeZone) {}

    public record Album(Long id, String name, String description) {}

    public record Image(Long id, String caption, String url) {}

    public record AlbumDetail(Long id, String name, String description, PageResponse<Image> images) {}

    public record Tree(Long id, String name) {}

    public record Member(Long id, String fullName, Gender gender, LifeStatus lifeStatus,
            GenealogyDate birthDate, GenealogyDate deathDate, GenealogyDate deathAnniversary,
            LocalDate dateOfBirth, LocalDate dateOfDeath,
            String biography, String hometown,
            String avatarUrl, Integer generationLevel, List<String> otherNames, String sharePath) {}
}
