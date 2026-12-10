package com.company.project.module.familytree.dto.response;

import java.util.List;

public final class GenealogyExcelResponse {
    private GenealogyExcelResponse() {}
    public record File(String filename, String base64) {}
    public record Preview(Long treeId, long treeVersion, String previewHash, int members, int relationships,
            List<String> warnings) {}
    public record Result(Long importId, Long treeId, long treeVersion, int members, int relationships) {}
}
