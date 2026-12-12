package com.company.project.module.familytree.controller;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.familytree.support.GenealogyExcelWorkbook;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

class GenealogyExcelIntegrationTest extends EventIntegrationFixture {
    @Autowired private GenealogyExcelWorkbook workbook;

    @Test
    void workbookCannotBypassPartnershipGuardAndHistoryRequiresExplicitOwnerConfirmation() throws Exception {
        var first = json.createObjectNode().put("fullName", "First");
        var second = json.createObjectNode().put("fullName", "Second");
        var adoption = json.createObjectNode().put("relationshipType", "PARENT_CHILD")
                .put("parentageKind", "ADOPTIVE").put("parentRole", "FATHER")
                .put("status", "ACCEPTED").put("episode", "adoption").put("sourceNote", "Register");
        var spouse = json.createObjectNode().put("relationshipType", "SPOUSE")
                .put("partnershipState", "ACTIVE").put("episode", "marriage").put("sourceNote", "Register");
        var rows = List.of(new GenealogyExcelWorkbook.RelationRow(0, "A", "B", adoption),
                new GenealogyExcelWorkbook.RelationRow(0, "A", "B", spouse));
        byte[] bytes = workbook.write(Map.of("A", first, "B", second), rows);
        var file = new MockMultipartFile("file", "people.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        long before = members.count();
        mvc.perform(multipart(treeBase() + "/excel/preview").file(file)
                .header("Authorization", bearer(owner))).andExpect(status().isConflict());
        assertThat(members.count()).isEqualTo(before);
        spouse.put("historicalRecordReason", "Owner attests recorded event, register page 12");
        bytes = workbook.write(Map.of("A", first, "B", second), rows);
        file = new MockMultipartFile("file", "people.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        var previewResult = mvc.perform(multipart(treeBase() + "/excel/preview").file(file)
                .header("Authorization", bearer(owner))).andExpect(status().isOk()).andReturn();
        var preview = json.readTree(previewResult.getResponse().getContentAsString()).path("data");
        assertThat(preview.path("warnings").toString()).contains("HISTORICAL_PARTNERSHIP_ATTESTATION_REQUIRED");
        mvc.perform(multipart(treeBase() + "/excel/confirm").file(file)
                .param("expectedTreeVersion", preview.path("treeVersion").asText())
                .param("previewHash", preview.path("previewHash").asText())
                .param("idempotencyKey", "historical-workbook-confirm")
                .header("Authorization", bearer(owner))).andExpect(status().isOk());
        assertThat(members.count()).isEqualTo(before + 2);
    }

    @Test
    void ownerPreviewAndConfirmAppendOnlyAndSameKeyReturnsSameResult() throws Exception {
        String path = treeBase() + "/excel";
        var profile = json.createObjectNode().put("fullName", "Synthetic imported person")
                .put("lifeStatus", "UNKNOWN").put("visibility", "MEMBERS_ONLY");
        var bytes = workbook.write(Map.of("P1", profile), List.of());
        var file = new MockMultipartFile("file", "people.xlsx",
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        mvc.perform(get(path + "/template").header("Authorization", bearer(reader)))
                .andExpect(status().isForbidden());
        var previewResponse = mvc.perform(multipart(path + "/preview").file(file)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andReturn();
        var preview = json.readTree(previewResponse.getResponse().getContentAsString()).path("data");
        assertThat(preview.path("members").intValue()).isEqualTo(1);
        long before = members.countByFamilyTreeClanId(clan.getId());
        String key = "synthetic-import-key-1";
        var first = mvc.perform(multipart(path + "/confirm").file(file)
                        .param("expectedTreeVersion", preview.path("treeVersion").asText())
                        .param("previewHash", preview.path("previewHash").asText())
                        .param("idempotencyKey", key).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andReturn();
        var second = mvc.perform(multipart(path + "/confirm").file(file)
                        .param("expectedTreeVersion", preview.path("treeVersion").asText())
                        .param("previewHash", preview.path("previewHash").asText())
                        .param("idempotencyKey", key).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andReturn();
        assertThat(json.readTree(first.getResponse().getContentAsString()).path("data"))
                .isEqualTo(json.readTree(second.getResponse().getContentAsString()).path("data"));
        assertThat(members.countByFamilyTreeClanId(clan.getId())).isEqualTo(before + 1);
    }

    @Test
    void exportedWorkbookCanBePreviewedAndConfirmedInAnEmptyDifferentClan() throws Exception {
        // Use a separate target clan to preserve clan-wide duplicate protection.
        var targetClan = newClan(owner);
        var targetTree = newTree(targetClan);
        String target = "/api/v1/family-trees/" + targetTree.getId() + "/excel";
        var exported = mvc.perform(get(treeBase() + "/excel/export")
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andReturn();
        var fileData = json.readTree(exported.getResponse().getContentAsString()).path("data");
        byte[] bytes = Base64.getDecoder().decode(fileData.path("base64").asText());
        var file = new MockMultipartFile("file", fileData.path("filename").asText(),
                "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", bytes);
        assertThat(members.countByFamilyTreeClanId(targetClan.getId())).isZero();
        var previewResponse = mvc.perform(multipart(target + "/preview").file(file)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andReturn();
        var preview = json.readTree(previewResponse.getResponse().getContentAsString()).path("data");
        assertThat(preview.path("members").intValue()).isEqualTo(1);
        assertThat(members.countByFamilyTreeClanId(targetClan.getId())).isZero();
        mvc.perform(multipart(target + "/confirm").file(file)
                        .param("expectedTreeVersion", preview.path("treeVersion").asText())
                        .param("previewHash", preview.path("previewHash").asText())
                        .param("idempotencyKey", "synthetic-export-roundtrip-1")
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        assertThat(members.countByFamilyTreeClanId(targetClan.getId())).isEqualTo(1);
        assertThat(members.countByFamilyTreeClanId(clan.getId())).isEqualTo(1);
    }

    @Test
    void rejectsAncestryCycleDuringPreviewWithoutWritingMembers() throws Exception {
        var personA = json.createObjectNode().put("fullName", "Synthetic A");
        var personB = json.createObjectNode().put("fullName", "Synthetic B");
        var relation = json.createObjectNode().put("relationshipType", "PARENT_CHILD")
                .put("parentageKind", "BIOLOGICAL").put("parentRole", "FATHER")
                .put("status", "ACCEPTED").put("sourceNote", "Synthetic");
        var bytes = workbook.write(Map.of("A", personA, "B", personB), List.of(
                new GenealogyExcelWorkbook.RelationRow(0, "A", "B", relation),
                new GenealogyExcelWorkbook.RelationRow(0, "B", "A", relation)));
        long before = members.countByFamilyTreeClanId(clan.getId());
        mvc.perform(multipart(treeBase() + "/excel/preview")
                        .file(new MockMultipartFile("file", "cycle.xlsx", "application/octet-stream", bytes))
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isConflict());
        assertThat(members.countByFamilyTreeClanId(clan.getId())).isEqualTo(before);
    }
}
