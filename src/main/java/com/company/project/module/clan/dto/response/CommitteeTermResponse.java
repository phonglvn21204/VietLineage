package com.company.project.module.clan.dto.response;

import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.clan.enums.CommitteePosition;
import java.time.LocalDate;
import java.util.List;

public record CommitteeTermResponse(Long id, Long clanId, String termName,
                                    LocalDate termStartDate, LocalDate termEndDate,
                                    ClanTermStatus status, String description,
                                    List<Appointment> appointments) {
    public record Appointment(Long id, Long familyMemberId, String fullName, Long userId,
                              CommitteePosition position, String customPositionTitle,
                              LocalDate startDate, LocalDate endDate) { }
}
