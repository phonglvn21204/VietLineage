package com.company.project.module.clan.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.clan.dto.request.CommitteeAppointmentRequest;
import com.company.project.module.clan.dto.request.CreateCommitteeTermRequest;
import com.company.project.module.clan.dto.response.CommitteeTermResponse;
import com.company.project.module.clan.service.CommitteeTermService;
import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/clans/{clanId}/committee-terms")
@RequiredArgsConstructor
public class CommitteeTermController {
    private final CommitteeTermService service;

    @GetMapping
    public ApiResponse<List<CommitteeTermResponse>> list(@PathVariable Long clanId) {
        return ApiResponse.success(service.list(clanId));
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CommitteeTermResponse> create(@PathVariable Long clanId,
            @Valid @RequestBody CreateCommitteeTermRequest request) {
        return ApiResponse.success(service.create(clanId, request));
    }

    @PostMapping("/{termId}/activate")
    public ApiResponse<CommitteeTermResponse> activate(@PathVariable Long clanId, @PathVariable Long termId) {
        return ApiResponse.success(service.activate(clanId, termId));
    }

    @PostMapping("/{termId}/close")
    public ApiResponse<CommitteeTermResponse> close(@PathVariable Long clanId, @PathVariable Long termId,
            @RequestParam LocalDate endDate) {
        return ApiResponse.success(service.close(clanId, termId, endDate));
    }

    @PostMapping("/{termId}/appointments")
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<CommitteeTermResponse> appoint(@PathVariable Long clanId, @PathVariable Long termId,
            @Valid @RequestBody CommitteeAppointmentRequest request) {
        return ApiResponse.success(service.appoint(clanId, termId, request));
    }

    @PostMapping("/{termId}/appointments/{appointmentId}/end")
    public ApiResponse<CommitteeTermResponse> endAppointment(@PathVariable Long clanId,
            @PathVariable Long termId, @PathVariable Long appointmentId, @RequestParam LocalDate endDate) {
        return ApiResponse.success(service.endAppointment(clanId, termId, appointmentId, endDate));
    }

    @DeleteMapping("/{termId}/appointments/{appointmentId}")
    public ApiResponse<CommitteeTermResponse> removeDraftAppointment(@PathVariable Long clanId,
            @PathVariable Long termId, @PathVariable Long appointmentId) {
        return ApiResponse.success(service.removeDraftAppointment(clanId, termId, appointmentId));
    }
}
