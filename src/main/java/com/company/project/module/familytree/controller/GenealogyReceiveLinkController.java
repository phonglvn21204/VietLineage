package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.service.GenealogyReceiveLinkService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/genealogy-imports/receive-links")
public class GenealogyReceiveLinkController {
    private final GenealogyReceiveLinkService service;
    public record Issue(@Positive long clanId) { }
    public record Resolve(@Positive long sourceClanId, @NotBlank @Size(max = 512) String token) { }

    @PostMapping
    public ApiResponse<GenealogyReceiveLinkService.Link> issue(@Valid @RequestBody Issue body) {
        return ApiResponse.success(service.issue(body.clanId()));
    }

    @PostMapping("/resolve")
    public ApiResponse<GenealogyReceiveLinkService.Recipient> resolve(@Valid @RequestBody Resolve body) {
        return ApiResponse.success(service.resolve(body.sourceClanId(), body.token()));
    }
}
