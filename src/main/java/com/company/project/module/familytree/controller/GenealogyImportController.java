package com.company.project.module.familytree.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.company.project.module.familytree.dto.response.GenealogyImportPreviewResponse;
import com.company.project.module.familytree.dto.response.GenealogyImportResponse;
import com.company.project.module.familytree.dto.response.GenealogyImportStatusResponse;
import com.company.project.module.familytree.service.GenealogyImportService;
import com.company.project.module.familytree.validator.GenealogyImportInput;
import com.company.project.module.familytree.validator.RequestParameterAllowlist;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

import lombok.RequiredArgsConstructor;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.Set;

@RestController
@Validated
@RequiredArgsConstructor
@RequestMapping("/api/v1/genealogy-imports")
public class GenealogyImportController {
    private final GenealogyImportService service;
    private final ObjectMapper json;

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public ApiResponse<GenealogyImportResponse> create(@RequestBody JsonNode body) {
        return ApiResponse.success(
                service.create(
                        GenealogyImportInput.parse(
                                body, "create", json, GenealogyImportCommands.Create.class)));
    }

    @GetMapping
    public ApiResponse<PageResponse<GenealogyImportResponse>> list(
            @RequestParam Long clanId,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "20") @Min(1) @Max(100) int size,
            @RequestParam Map<String, String> parameters) {
        RequestParameterAllowlist.allow(
                parameters, Set.of("clanId", "page", "size"), "Unsupported import parameter");
        return ApiResponse.success(
                service.list(clanId, PageRequest.of(page, size, Sort.by("id").descending())));
    }

    @GetMapping("/{id}")
    public ApiResponse<GenealogyImportResponse> get(@PathVariable Long id) {
        return ApiResponse.success(service.get(id));
    }

    @GetMapping("/{id}/status")
    public ApiResponse<GenealogyImportStatusResponse> status(@PathVariable Long id) {
        return ApiResponse.success(service.status(id));
    }

    @GetMapping("/{id}/result")
    public ApiResponse<GenealogyImportResponse> result(@PathVariable Long id) {
        return ApiResponse.success(service.get(id));
    }

    @GetMapping("/{id}/candidates")
    public ApiResponse<JsonNode> candidates(@PathVariable Long id) {
        return ApiResponse.success(service.candidates(id));
    }

    @PutMapping("/{id}/disclosure")
    public ApiResponse<GenealogyImportResponse> disclose(
            @PathVariable Long id, @RequestBody JsonNode body) {
        return ApiResponse.success(
                service.disclose(
                        id,
                        GenealogyImportInput.parse(
                                body,
                                "disclosure",
                                json,
                                GenealogyImportCommands.Disclosure.class)));
    }

    @PutMapping("/{id}/plan")
    public ApiResponse<GenealogyImportResponse> plan(
            @PathVariable Long id, @RequestBody JsonNode body) {
        return ApiResponse.success(
                service.plan(
                        id,
                        GenealogyImportInput.parse(
                                body, "plan", json, GenealogyImportCommands.Plan.class)));
    }

    @PostMapping("/{id}/draft")
    public ApiResponse<GenealogyImportResponse> draft(@PathVariable Long id, @RequestBody JsonNode body) {
        return ApiResponse.success(service.draft(id,
                GenealogyImportInput.parse(body, "draft", json, GenealogyImportCommands.Draft.class)));
    }

    @PostMapping("/{id}/preview")
    public ApiResponse<GenealogyImportPreviewResponse> preview(
            @PathVariable Long id, @RequestBody JsonNode body) {
        return ApiResponse.success(
                service.preview(
                        id,
                        GenealogyImportInput.parse(
                                        body,
                                        "preview",
                                        json,
                                        GenealogyImportCommands.Command.class)
                                .expectedVersion()));
    }

    @PostMapping("/{id}/{action}")
    public ApiResponse<GenealogyImportResponse> act(
            @PathVariable Long id, @PathVariable String action, @RequestBody JsonNode body) {
        if (!Set.of("accept", "confirm", "execute", "cancel").contains(action)) {
            throw GenealogyImportInput.invalid();
        }
        var c =
                GenealogyImportInput.parse(
                        body, action, json, GenealogyImportCommands.Command.class);
        return ApiResponse.success(
                switch (action) {
                    case "accept" -> service.accept(id, c.expectedVersion());
                    case "confirm" -> service.confirm(id, c);
                    case "execute" -> service.execute(id, c);
                    default -> service.cancel(id, c);
                });
    }
}
