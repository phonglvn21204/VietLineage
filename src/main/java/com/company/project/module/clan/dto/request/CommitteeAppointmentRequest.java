package com.company.project.module.clan.dto.request;

import com.company.project.module.clan.enums.CommitteePosition;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record CommitteeAppointmentRequest(
        @NotNull Long familyMemberId,
        Long userId,
        @NotNull CommitteePosition position,
        @Size(max = 255) String customPositionTitle,
        @NotNull LocalDate startDate,
        LocalDate endDate) { }
