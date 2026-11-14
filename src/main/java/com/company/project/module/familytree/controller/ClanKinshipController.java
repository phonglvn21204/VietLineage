package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.response.ClanKinshipResponse;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipMode;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.familytree.service.KinshipService;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import java.time.LocalDate;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@Validated
@RequestMapping("/api/v1/clans/{clanId}")
public class ClanKinshipController {
    private final KinshipService service;

    @GetMapping("/kinship")
    public ApiResponse<ClanKinshipResponse> kinship(
            @PathVariable @Positive Long clanId,
            @RequestParam @Positive Long settingsTreeId,
            @RequestParam @Positive Long fromMemberId,
            @RequestParam @Positive Long toMemberId,
            @RequestParam(required = false) @Positive Long linkedClanId,
            @RequestParam(defaultValue = "20") @Min(1) @Max(40) int maxDepth,
            @RequestParam(defaultValue = "5") @Min(1) @Max(20) int maxPaths,
            @RequestParam(defaultValue = "false") boolean includeArchived,
            @RequestParam(defaultValue = "FAMILY") KinshipMode mode,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
                    LocalDate asOf,
            @RequestParam(required = false) KinshipVocabulary kinshipVocabulary,
            @RequestParam(required = false) KinshipJuniorAddress kinshipJuniorAddress,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(
                parameters,
                Set.of(
                        "settingsTreeId",
                        "fromMemberId",
                        "toMemberId",
                        "linkedClanId",
                        "maxDepth",
                        "maxPaths",
                        "includeArchived",
                        "mode",
                        "asOf",
                        "kinshipVocabulary",
                        "kinshipJuniorAddress"),
                "Unsupported kinship parameter");
        RequestParameterAllowlist.requireBound(
                parameters,
                "kinshipVocabulary",
                kinshipVocabulary,
                "Kinship vocabulary and junior address must not be blank");
        RequestParameterAllowlist.requireBound(
                parameters,
                "kinshipJuniorAddress",
                kinshipJuniorAddress,
                "Kinship vocabulary and junior address must not be blank");
        if (linkedClanId != null && linkedClanId.equals(clanId)) {
            throw new com.company.project.common.exception.BadRequestException("Linked clan must be different from primary clan");
        }
        return ApiResponse.success(
                service.kinshipInClan(
                        clanId,
                        settingsTreeId,
                        fromMemberId,
                        toMemberId,
                        linkedClanId,
                        maxDepth,
                        maxPaths,
                        includeArchived,
                        mode,
                        asOf,
                        kinshipVocabulary,
                        kinshipJuniorAddress));
    }
}
