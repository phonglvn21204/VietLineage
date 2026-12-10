package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.response.GenealogyExcelResponse;

public interface GenealogyExcelService {
    GenealogyExcelResponse.File export(Long treeId);
    GenealogyExcelResponse.File template(Long treeId);
    GenealogyExcelResponse.Preview preview(Long treeId, byte[] bytes);
    GenealogyExcelResponse.Result confirm(Long treeId, byte[] bytes, long version, String hash, String key);
}
