package com.company.project.module.familytree.controller;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.GenealogyExcelImportRepository;
import com.company.project.module.familytree.repository.ModificationHistoryRepository;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.GenealogyExcelWorkbook;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GenealogyExcelContractIntegrationTest extends EventIntegrationFixture {
    @Autowired private GenealogyExcelWorkbook workbook;
    @Autowired private GenealogyExcelImportRepository imports;
    @Autowired private SubscriptionSettingsRepository settings;
    @Autowired private ModificationHistoryRepository histories;
    @SpyBean private GenealogyAudit audit;

    @Test
    void staleTreeVersionCannotConfirmAndFreshPreviewCan() throws Exception {
        var file = workbookFile("New person A");
        JsonNode oldPreview = preview(file, owner, 200);
        var changed = trees.findById(tree.getId()).orElseThrow();
        changed.setName("Renamed before confirmation");
        trees.saveAndFlush(changed);
        long version = treeVersion();
        assertThat(version).isGreaterThan(oldPreview.path("treeVersion").longValue());
        long before = memberCount();
        String key = "stale-version-key-01";

        confirm(file, oldPreview, key, owner, 409);
        assertUnchanged(before, version, key);
        JsonNode fresh = preview(file, owner, 200);
        assertThat(fresh.path("previewHash").asText()).isNotEqualTo(oldPreview.path("previewHash").asText());
        confirm(file, fresh, key, owner, 200);
        assertThat(memberCount()).isEqualTo(before + 1);
    }

    @Test
    void formerOwnerCannotConfirmAndNewOwnerMustPreviewAsThemselves() throws Exception {
        var file = workbookFile("New person B");
        JsonNode original = preview(file, owner, 200);
        var persistedClan = clans.findById(clan.getId()).orElseThrow();
        persistedClan.setOwner(reader);
        clans.saveAndFlush(persistedClan);
        long before = memberCount();
        long version = treeVersion();
        String key = "owner-changed-key-01";

        confirm(file, original, key, owner, 403);
        confirm(file, original, key, reader, 409);
        assertUnchanged(before, version, key);
        JsonNode current = preview(file, reader, 200);
        assertThat(current.path("previewHash").asText()).isNotEqualTo(original.path("previewHash").asText());
        confirm(file, current, key, reader, 200);
        assertThat(memberCount()).isEqualTo(before + 1);
    }

    @Test
    void keyCannotBindDifferentFileOrHashAndDifferentKeyCannotReimportFile() throws Exception {
        var first = workbookFile("New person C");
        var second = workbookFile("New person D");
        JsonNode initial = preview(first, owner, 200);
        String key = "key-conflict-test-01";
        JsonNode saved = confirm(first, initial, key, owner, 200);
        long before = memberCount();
        long version = treeVersion();
        JsonNode secondPreview = preview(second, owner, 200);

        confirm(second, secondPreview, key, owner, 409);
        var changedHash = (ObjectNode) initial.deepCopy();
        changedHash.put("previewHash", "b".repeat(64));
        confirm(first, changedHash, key, owner, 409);
        String duplicateKey = "different-key-test-01";
        var freshVersion = (ObjectNode) initial.deepCopy();
        freshVersion.put("treeVersion", version);
        confirm(first, freshVersion, duplicateKey, owner, 409);
        assertUnchanged(before, version, duplicateKey);
        assertThat(confirm(first, initial, key, owner, 200)).isEqualTo(saved);
        assertThat(memberCount()).isEqualTo(before);
    }

    @Test
    void fileChangedAfterPreviewCannotBeConfirmedEvenAtSameTreeVersion() throws Exception {
        var first = workbookFile("New person E");
        var different = workbookFile("New person F");
        JsonNode initial = preview(first, owner, 200);
        long before = memberCount();
        long version = treeVersion();
        String key = "changed-file-key-01";
        confirm(different, initial, key, owner, 409);
        assertUnchanged(before, version, key);
    }

    @Test
    void quotaIsRecheckedAtConfirmationAndExactFitWorks() throws Exception {
        var file = workbookFile("New person G");
        JsonNode initial = preview(file, owner, 200);
        long before = memberCount();
        long version = treeVersion();
        var policy = settings.findById(1L).orElseThrow();
        int previous = policy.getFreeMaxMembers();
        String key = "quota-recheck-key-01";
        try {
            policy.setFreeMaxMembers(Math.toIntExact(before));
            settings.saveAndFlush(policy);
            confirm(file, initial, key, owner, 409);
            assertUnchanged(before, version, key);
            preview(file, owner, 409);

            var allowed = settings.findById(1L).orElseThrow();
            allowed.setFreeMaxMembers(Math.toIntExact(before + 1));
            settings.saveAndFlush(allowed);
            confirm(file, preview(file, owner, 200), key, owner, 200);
            assertThat(memberCount()).isEqualTo(before + 1);
        } finally {
            var restored = settings.findById(1L).orElseThrow();
            restored.setFreeMaxMembers(previous);
            settings.saveAndFlush(restored);
        }
    }

    @Test
    void overLimitFileAndWorkbookRowsAreRejectedBeforeImport() throws Exception {
        long before = memberCount();
        long version = treeVersion();
        preview(new MockMultipartFile("file", "large.xlsx", "application/octet-stream",
                new byte[GenealogyExcelWorkbook.MAX_FILE_BYTES + 1]), owner, 400);
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        for (int i = 0; i <= GenealogyExcelWorkbook.MAX_MEMBERS; i++) {
            people.put("P" + i, json.createObjectNode().put("fullName", "Limit person " + i));
        }
        var file = new MockMultipartFile("file", "rows.xlsx", "application/octet-stream",
                workbook.write(people, List.of()));
        preview(file, owner, 400);
        assertThat(memberCount()).isEqualTo(before);
        assertThat(treeVersion()).isEqualTo(version);
    }

    @Test
    void auditFailureAfterLedgerFlushRollsBackWholeImportAndAllowsRetry() throws Exception {
        var file = workbookFile("Rollback person");
        JsonNode initial = preview(file, owner, 200);
        long before = memberCount();
        long version = treeVersion();
        long auditCount = historyCount();
        String key = "rollback-audit-key-01";
        doThrow(new GenealogyException("EXCEL_TEST_ROLLBACK", "Synthetic audit failure", HttpStatus.CONFLICT))
                .doCallRealMethod()
                .when(audit).record(any(FamilyTree.class), eq("IMPORT"), eq("GENEALOGY_EXCEL"),
                        anyLong(), anyLong(), anyLong());

        confirm(file, initial, key, owner, 409);
        verify(audit).record(any(FamilyTree.class), eq("IMPORT"), eq("GENEALOGY_EXCEL"),
                anyLong(), anyLong(), anyLong());
        assertUnchanged(before, version, key);
        assertThat(historyCount()).isEqualTo(auditCount);
        confirm(file, initial, key, owner, 200);
        assertThat(memberCount()).isEqualTo(before + 1);
        assertThat(imports.findByTreeIdAndIdempotencyKey(tree.getId(), key)).isPresent();
    }

    private MockMultipartFile workbookFile(String name) {
        var profile = json.createObjectNode().put("fullName", name)
                .put("lifeStatus", "UNKNOWN").put("visibility", "MEMBERS_ONLY");
        return new MockMultipartFile("file", "people.xlsx", "application/octet-stream",
                workbook.write(Map.of("P1", profile), List.of()));
    }

    private JsonNode preview(MockMultipartFile file, User actor, int expected) throws Exception {
        var response = mvc.perform(multipart(treeBase() + "/excel/preview").file(file)
                        .header("Authorization", bearer(actor)))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).path("data");
    }

    private JsonNode confirm(MockMultipartFile file, JsonNode p, String key, User actor, int expected)
            throws Exception {
        var response = mvc.perform(multipart(treeBase() + "/excel/confirm").file(file)
                        .param("expectedTreeVersion", p.path("treeVersion").asText())
                        .param("previewHash", p.path("previewHash").asText())
                        .param("idempotencyKey", key).header("Authorization", bearer(actor)))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).path("data");
    }

    private long memberCount() {
        return members.countByFamilyTreeClanId(clan.getId());
    }

    private long treeVersion() {
        return trees.findById(tree.getId()).orElseThrow().getVersion();
    }

    private long historyCount() {
        return histories.findByFamilyTreeId(tree.getId(), PageRequest.of(0, 1)).getTotalElements();
    }

    private void assertUnchanged(long count, long version, String key) {
        assertThat(memberCount()).isEqualTo(count);
        assertThat(treeVersion()).isEqualTo(version);
        assertThat(imports.findByTreeIdAndIdempotencyKey(tree.getId(), key)).isEmpty();
    }
}
