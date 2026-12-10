package com.company.project.module.familytree.controller;

import com.company.project.common.exception.BadRequestException;
import com.company.project.common.response.ApiResponse;
import com.company.project.module.familytree.dto.response.GenealogyExcelResponse;
import com.company.project.module.familytree.service.GenealogyExcelService;
import com.company.project.module.familytree.support.GenealogyExcelWorkbook;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import java.io.IOException;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/family-trees/{treeId}/excel")
public class GenealogyExcelController {
    private final GenealogyExcelService service;

    @GetMapping("/export")
    public ResponseEntity<ApiResponse<GenealogyExcelResponse.File>> export(@PathVariable Long treeId) {
        return privateResponse(service.export(treeId));
    }

    @GetMapping("/template")
    public ResponseEntity<ApiResponse<GenealogyExcelResponse.File>> template(@PathVariable Long treeId) {
        return privateResponse(service.template(treeId));
    }

    @PostMapping(value = "/preview", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<GenealogyExcelResponse.Preview>> preview(@PathVariable Long treeId,
            @RequestParam("file") MultipartFile file) {
        return privateResponse(service.preview(treeId, bytes(file)));
    }

    @PostMapping(value = "/confirm", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ApiResponse<GenealogyExcelResponse.Result>> confirm(@PathVariable Long treeId,
            @RequestParam("file") MultipartFile file, @RequestParam long expectedTreeVersion,
            @RequestParam String previewHash, @RequestParam String idempotencyKey) {
        return privateResponse(service.confirm(treeId, bytes(file), expectedTreeVersion, previewHash, idempotencyKey));
    }

    private byte[] bytes(MultipartFile file) {
        if (file.isEmpty() || file.getSize() > GenealogyExcelWorkbook.MAX_FILE_BYTES
                || file.getOriginalFilename() == null
                || !file.getOriginalFilename().toLowerCase(java.util.Locale.ROOT).endsWith(".xlsx")) {
            throw new BadRequestException("Select an XLSX file up to 2 MiB");
        }
        try {
            return file.getBytes();
        } catch (IOException failure) {
            throw new BadRequestException("Cannot read XLSX file");
        }
    }

    private <T> ResponseEntity<ApiResponse<T>> privateResponse(T data) {
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(ApiResponse.success(data));
    }
}
