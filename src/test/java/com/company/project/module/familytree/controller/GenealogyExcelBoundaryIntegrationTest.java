package com.company.project.module.familytree.controller;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.PartnershipState;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.support.GenealogyExcelWorkbook;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GenealogyExcelBoundaryIntegrationTest extends EventIntegrationFixture {
    @Autowired private GenealogyExcelWorkbook workbook;
    @Autowired private FamilyRelationshipRepository relationships;

    @ParameterizedTest
    @CsvSource(value = {"NULL,NULL", "NULL,1970-01-01", "1970-01-01,NULL", "1970-01-01,1970-01-01"},
            nullValues = "NULL")
    void foldedNameAndCompatibleBirthDatesBlockDuplicatesInsideWorkbook(String firstBirth, String secondBirth)
            throws Exception {
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("FIRST", profile("Đặng Văn An", firstBirth));
        people.put("SECOND", profile("dang van an", secondBirth));
        var before = snapshot();

        JsonNode error = preview(file(people, List.of()), 400);

        assertThat(error.path("message").asText()).contains("Potential duplicate at Members row");
        assertThat(snapshot()).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL,1970-01-01,409", "1970-01-01,NULL,409",
            "1970-01-01,1970-01-01,409", "1970-01-01,1980-01-01,200"}, nullValues = "NULL")
    void duplicateProtectionSpansClanTreesButDistinctExactBirthDatesRemainImportable(
            String existingBirth, String incomingBirth, int expectedStatus) throws Exception {
        var otherTree = newTree(clan);
        FamilyMember existing = newMember(otherTree, "Đặng Văn An");
        LocalDate birth = existingBirth == null ? null : LocalDate.parse(existingBirth);
        existing.setBirthDate(GenealogyDate.exact(birth));
        existing.setDateOfBirth(birth);
        members.saveAndFlush(existing);
        var before = snapshot();
        var input = file(Map.of("NEW", profile("dang van an", incomingBirth)), List.of());

        JsonNode response = preview(input, expectedStatus);

        assertThat(snapshot()).isEqualTo(before);
        if (expectedStatus == 409) {
            assertThat(response.path("errorCode").asText()).isEqualTo("EXCEL_IMPORT_CONFLICT");
            assertThat(response.path("message").asText()).contains("Potential duplicate member already exists in clan");
        } else {
            JsonNode saved = confirm(input, response.path("data"), "distinct-exact-birth-01");
            assertThat(saved.path("members").intValue()).isEqualTo(1);
            assertThat(members.countByFamilyTreeClanId(clan.getId())).isEqualTo(before.members() + 1);
            FamilyMember unchanged = members.findById(existing.getId()).orElseThrow();
            assertThat(unchanged.getDateOfBirth()).isEqualTo(LocalDate.of(1970, 1, 1));
            assertThat(unchanged.getFullName()).isEqualTo("Đặng Văn An");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"MISSING_SECOND_PARENT", "MISSING_PARTNERSHIP", "UNACCEPTED_PARTNERSHIP"})
    void acceptedBiologicalParentsNeedBothExplicitParentsAndAcceptedPartnership(String missingFact)
            throws Exception {
        var rows = new ArrayList<GenealogyExcelWorkbook.RelationRow>();
        rows.add(parent("FATHER", "CHILD", "FATHER"));
        if (!missingFact.equals("MISSING_SECOND_PARENT")) {
            rows.add(parent("MOTHER", "CHILD", "MOTHER"));
        }
        if (!missingFact.equals("MISSING_PARTNERSHIP")) {
            ObjectNode facts = partnership();
            if (missingFact.equals("UNACCEPTED_PARTNERSHIP")) {
                facts.put("status", "PROPOSED");
            }
            rows.add(new GenealogyExcelWorkbook.RelationRow(0, "FATHER", "MOTHER", facts));
        }
        var before = snapshot();

        JsonNode error = preview(file(family(), rows), 400);

        assertThat(error.path("message").asText())
                .contains("Accepted biological parent requires both explicit parents and their partnership");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void completeFamilyImportsExactlyTheExplicitEdgesAndExportsTheirFacts() throws Exception {
        ObjectNode partnership = partnership().put("validFrom", "1999-04-05")
                .put("description", "Synthetic marriage record");
        var input = file(family(), List.of(
                new GenealogyExcelWorkbook.RelationRow(0, "FATHER", "MOTHER", partnership),
                parent("FATHER", "CHILD", "FATHER"), parent("MOTHER", "CHILD", "MOTHER")));
        var before = snapshot();
        JsonNode prepared = preview(input, 200).path("data");
        assertThat(prepared.path("members").intValue()).isEqualTo(3);
        assertThat(prepared.path("relationships").intValue()).isEqualTo(3);
        assertThat(snapshot()).isEqualTo(before);

        JsonNode saved = confirm(input, prepared, "explicit-biological-family-01");

        assertThat(saved.path("members").intValue()).isEqualTo(3);
        assertThat(saved.path("relationships").intValue()).isEqualTo(3);
        assertThat(members.countByFamilyTreeClanId(clan.getId())).isEqualTo(before.members() + 3);
        List<FamilyRelationship> written = relationships.findByFamilyTreeIdAndStatus(
                tree.getId(), RelationshipStatus.ACCEPTED);
        assertThat(written).hasSize(3);
        assertThat(written).allSatisfy(edge -> {
            assertThat(edge.getFromMember().getId()).isPositive();
            assertThat(edge.getToMember().getId()).isPositive();
            assertThat(edge.getFromMember().getId()).isNotEqualTo(member.getId());
            assertThat(edge.getToMember().getId()).isNotEqualTo(member.getId());
        });
        assertThat(written.stream().filter(edge -> edge.getRelationshipType() == RelationshipType.PARENT_CHILD)
                .toList()).extracting(edge -> edge.getFromMember().getFullName(),
                        edge -> edge.getToMember().getFullName(), FamilyRelationship::getParentRole)
                .containsExactlyInAnyOrder(tuple("Synthetic father", "Synthetic child", ParentRole.FATHER),
                        tuple("Synthetic mother", "Synthetic child", ParentRole.MOTHER));
        var spouse = written.stream().filter(edge -> edge.getRelationshipType() == RelationshipType.SPOUSE)
                .findFirst().orElseThrow();
        assertThat(List.of(spouse.getFromMember().getFullName(), spouse.getToMember().getFullName()))
                .containsExactlyInAnyOrder("Synthetic father", "Synthetic mother");
        assertThat(spouse.getFromMember().getId()).isLessThan(spouse.getToMember().getId());

        var exported = workbook.read(download(treeBase() + "/excel/export", "vietlineage-tree-" + tree.getId() + ".xlsx"));
        assertThat(exported.members()).hasSize(4);
        assertThat(exported.relations()).hasSize(3);
        var exportedSpouse = exported.relations().stream()
                .filter(row -> row.facts().path("relationshipType").asText().equals("SPOUSE"))
                .findFirst().orElseThrow();
        assertThat(exportedSpouse.facts().path("status").asText()).isEqualTo("ACCEPTED");
        assertThat(exportedSpouse.facts().path("visibility").asText()).isEqualTo("MEMBERS_ONLY");
        assertThat(exportedSpouse.facts().path("partnershipState").asText()).isEqualTo("ACTIVE");
        assertThat(exportedSpouse.facts().path("episode").asText()).isEqualTo("MARRIAGE-1");
        assertThat(exportedSpouse.facts().path("sourceNote").asText()).isEqualTo("Synthetic marriage source");
        assertThat(exportedSpouse.facts().path("description").asText()).isEqualTo("Synthetic marriage record");
        assertThat(exportedSpouse.facts().at("/validFrom/year").intValue()).isEqualTo(1999);
        assertThat(exportedSpouse.facts().at("/validFrom/month").intValue()).isEqualTo(4);
        assertThat(exportedSpouse.facts().at("/validFrom/day").intValue()).isEqualTo(5);
        assertThat(exportedSpouse.facts().has("validUntil")).isFalse();
        assertThat(exportedSpouse.facts().has("parentRole")).isFalse();
    }

    @ParameterizedTest
    @ValueSource(strings = {"EXISTING_FROM", "EXISTING_TO", "SELF"})
    void relationshipEndpointsMustBelongToDistinctWorkbookRows(String endpoint) throws Exception {
        String existingKey = "M" + member.getId();
        String from = endpoint.equals("EXISTING_FROM") ? existingKey : "NEW";
        String to = endpoint.equals("EXISTING_TO") ? existingKey : "NEW";
        var relation = new GenealogyExcelWorkbook.RelationRow(0, from, to,
                json.createObjectNode().put("relationshipType", "SIBLING_ASSERTION")
                        .put("sourceNote", "Synthetic sibling assertion"));
        var before = snapshot();

        JsonNode error = preview(file(Map.of("NEW", profile("Synthetic new sibling", null)), List.of(relation)), 400);

        assertThat(error.path("message").asText()).contains("Unknown or self relationship");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void reversingPartnershipEndpointsDoesNotBypassDuplicateRelationshipGate() throws Exception {
        var input = file(family(), List.of(
                new GenealogyExcelWorkbook.RelationRow(0, "FATHER", "MOTHER", partnership()),
                new GenealogyExcelWorkbook.RelationRow(0, "MOTHER", "FATHER", partnership())));
        var before = snapshot();

        JsonNode error = preview(input, 400);

        assertThat(error.path("message").asText()).contains("Duplicate relationship at row");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void exportIncludesOnlyActiveInternalProfilesAndNeverAccountOrAvatarData() throws Exception {
        FamilyMember active = newMember(tree, "Synthetic active relative");
        member.setUser(reader);
        member.setAvatarUrl("https://example.test/private-avatar-marker");
        members.saveAndFlush(member);
        FamilyMember archived = newMember(tree, "Hidden archived profile");
        archived.setArchived(true);
        FamilyMember erasure = newMember(tree, "Hidden erasure profile");
        erasure.setErasurePending(true);
        FamilyMember removed = newMember(tree, "Hidden removed profile");
        removed.setDirectIdentifiersRemoved(true);
        FamilyMember merged = newMember(tree, "Hidden merged profile");
        merged.setMergedInto(active);
        FamilyMember imported = newMember(tree, "Hidden imported profile");
        var otherTree = newTree(clan);
        imported.setImportedToTreeId(otherTree.getId());
        members.saveAllAndFlush(List.of(archived, erasure, removed, merged, imported));
        FamilyMember other = newMember(otherTree, "Hidden other tree profile");
        relationships.saveAllAndFlush(List.of(exportEdge(member, active), exportEdge(member, archived),
                exportEdge(member, other)));
        var before = snapshot();

        var exported = workbook.read(download(treeBase() + "/excel/export", "vietlineage-tree-" + tree.getId() + ".xlsx"));

        assertThat(exported.members()).extracting(GenealogyExcelWorkbook.MemberRow::key)
                .containsExactlyInAnyOrder("M" + member.getId(), "M" + active.getId());
        assertThat(exported.members()).allSatisfy(row -> {
            assertThat(row.profile().has("userId")).isFalse();
            assertThat(row.profile().has("familyTreeId")).isFalse();
            assertThat(row.profile().has("avatarUrl")).isFalse();
            assertThat(row.profile().toString()).doesNotContain("private-avatar-marker", "Hidden");
        });
        assertThat(exported.relations()).hasSize(1);
        assertThat(exported.relations().get(0).from()).isEqualTo("M" + member.getId());
        assertThat(exported.relations().get(0).to()).isEqualTo("M" + active.getId());
        assertThat(exported.relations().get(0).facts().path("status").asText()).isEqualTo("PROPOSED");
        assertThat(snapshot()).isEqualTo(before);
    }

    @Test
    void ownerCanDownloadTemplateAndEmptyTreeExportWithHeadersAndNoDataRows() throws Exception {
        var emptyTree = newTree(clan);
        String empty = "/api/v1/family-trees/" + emptyTree.getId() + "/excel";
        var before = snapshot();
        List<byte[]> downloads = List.of(download(empty + "/template", "vietlineage-template.xlsx"),
                download(empty + "/export", "vietlineage-tree-" + emptyTree.getId() + ".xlsx"));

        for (byte[] bytes : downloads) {
            try (var xlsx = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
                assertThat(xlsx.getNumberOfSheets()).isEqualTo(3);
                assertThat(xlsx.getSheet("Instructions").getRow(0).getCell(0).getStringCellValue())
                        .isEqualTo("VIETLINEAGE_XLSX_V1");
                assertThat(xlsx.getSheet("Members").getLastRowNum()).isZero();
                assertThat(xlsx.getSheet("Members").getRow(0).getCell(0).getStringCellValue()).isEqualTo("memberKey");
                assertThat(xlsx.getSheet("Members").getRow(0).getCell(1).getStringCellValue()).isEqualTo("fullName");
                assertThat(xlsx.getSheet("Relationships").getLastRowNum()).isZero();
                assertThat(xlsx.getSheet("Relationships").getRow(0).getCell(0).getStringCellValue()).isEqualTo("fromKey");
                assertThat(xlsx.getSheet("Relationships").getRow(0).getCell(1).getStringCellValue()).isEqualTo("toKey");
            }
        }
        assertThat(snapshot()).isEqualTo(before);
    }

    private ObjectNode profile(String name, String birth) {
        ObjectNode profile = json.createObjectNode().put("fullName", name)
                .put("lifeStatus", "UNKNOWN").put("visibility", "MEMBERS_ONLY");
        if (birth != null) {
            profile.put("birthDate", birth);
        }
        return profile;
    }

    private Map<String, ObjectNode> family() {
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("FATHER", profile("Synthetic father", "1970-01-01"));
        people.put("MOTHER", profile("Synthetic mother", "1972-01-01"));
        people.put("CHILD", profile("Synthetic child", "2000-01-01"));
        return people;
    }

    private GenealogyExcelWorkbook.RelationRow parent(String parent, String child, String role) {
        ObjectNode facts = json.createObjectNode().put("relationshipType", "PARENT_CHILD")
                .put("parentageKind", "BIOLOGICAL").put("parentRole", role)
                .put("status", "ACCEPTED").put("sourceNote", "Synthetic parent source");
        return new GenealogyExcelWorkbook.RelationRow(0, parent, child, facts);
    }

    private ObjectNode partnership() {
        return json.createObjectNode().put("relationshipType", "SPOUSE").put("status", "ACCEPTED")
                .put("partnershipState", "ACTIVE").put("episode", "MARRIAGE-1")
                .put("sourceNote", "Synthetic marriage source");
    }

    private FamilyRelationship exportEdge(FamilyMember from, FamilyMember to) {
        return FamilyRelationship.builder().familyTree(tree).fromMember(from).toMember(to)
                .relationshipType(RelationshipType.SPOUSE).status(RelationshipStatus.PROPOSED)
                .partnershipState(PartnershipState.ACTIVE).episode("MARRIAGE-EXPORT")
                .visibility(GenealogyVisibility.MEMBERS_ONLY).sourceNote("Synthetic historical edge").build();
    }

    private MockMultipartFile file(Map<String, ObjectNode> people, List<GenealogyExcelWorkbook.RelationRow> edges) {
        return new MockMultipartFile("file", "batch2.xlsx", "application/octet-stream", workbook.write(people, edges));
    }

    private JsonNode preview(MockMultipartFile input, int expectedStatus) throws Exception {
        var response = mvc.perform(multipart(treeBase() + "/excel/preview").file(input)
                        .header("Authorization", bearer(owner)))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse();
        return json.readTree(response.getContentAsString());
    }

    private JsonNode confirm(MockMultipartFile input, JsonNode preview, String key) throws Exception {
        var response = mvc.perform(multipart(treeBase() + "/excel/confirm").file(input)
                        .param("expectedTreeVersion", preview.path("treeVersion").asText())
                        .param("previewHash", preview.path("previewHash").asText())
                        .param("idempotencyKey", key).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).path("data");
    }

    private byte[] download(String path, String expectedFilename) throws Exception {
        var response = mvc.perform(get(path).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andReturn().getResponse();
        JsonNode data = json.readTree(response.getContentAsString()).path("data");
        assertThat(data.path("filename").asText()).isEqualTo(expectedFilename);
        return Base64.getDecoder().decode(data.path("base64").asText());
    }

    private Snapshot snapshot() {
        return new Snapshot(members.countByFamilyTreeClanId(clan.getId()),
                relationships.count((root, query, cb) -> cb.equal(root.get("familyTree").get("id"), tree.getId())),
                trees.findById(tree.getId()).orElseThrow().getVersion());
    }

    private record Snapshot(long members, long relationships, long treeVersion) {}
}
