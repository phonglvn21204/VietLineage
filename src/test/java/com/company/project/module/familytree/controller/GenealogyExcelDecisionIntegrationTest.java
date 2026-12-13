package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.exception.GenealogyException;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.GenealogyExcelImportRepository;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.company.project.module.familytree.support.GenealogyExcelWorkbook;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class GenealogyExcelDecisionIntegrationTest extends EventIntegrationFixture {
    @Autowired
    private GenealogyExcelWorkbook workbook;
    @Autowired
    private FamilyRelationshipRepository relationships;
    @Autowired
    private GenealogyExcelImportRepository imports;
    @Autowired
    private ClanRoleRepository roles;
    @Autowired
    private JdbcTemplate jdbc;
    @SpyBean
    private GenealogyAudit audit;

    @Test
    void unknownNamesRemainSeparateEvenWhenTheirPlaceholderMatchesAnExistingName() throws Exception {
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("UNKNOWN_A", profile(member.getFullName(), null).put("unknownName", true));
        people.put("UNKNOWN_B", profile(member.getFullName(), null).put("unknownName", true));

        append(file(people, List.of()), 2, 0);

        assertThat(importedMembers()).hasSize(2).allSatisfy(person -> {
            assertThat(person.isUnknownName()).isTrue();
            assertThat(person.getFullName()).isEqualTo(member.getFullName());
            assertThat(person.getDateOfBirth()).isNull();
            assertThat(person.getUser()).isNull();
        });
        assertThat(importedMembers()).extracting(FamilyMember::getId).doesNotHaveDuplicates();
    }

    @Test
    void mixedUnknownAndNamedRowsUseOnlyKnownNamesForClanDuplicateChecks() throws Exception {
        FamilyMember existing = newMember(tree, "Synthetic known profile");
        existing.setBirthDate(GenealogyDate.exact(LocalDate.of(1970, 1, 1)));
        existing.setDateOfBirth(LocalDate.of(1970, 1, 1));
        members.saveAndFlush(existing);
        FamilyMember unknown = newMember(tree, "Synthetic named newcomer");
        unknown.setUnknownName(true);
        members.saveAndFlush(unknown);
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("UNKNOWN", profile("Synthetic known profile", "1970-01-01").put("unknownName", true));
        people.put("KNOWN", profile("Synthetic known profile", "1980-01-01"));
        people.put("NEWCOMER", profile("Synthetic named newcomer", null));

        JsonNode saved = append(file(people, List.of()), 3, 0);

        assertThat(saved.path("members").asInt()).isEqualTo(3);
        var written = importedMembers().stream()
                .filter(person -> !person.getId().equals(existing.getId()) && !person.getId().equals(unknown.getId()))
                .toList();
        assertThat(written).extracting(FamilyMember::getFullName, FamilyMember::isUnknownName,
                        FamilyMember::getDateOfBirth)
                .containsExactlyInAnyOrder(
                        tuple("Synthetic known profile", true, LocalDate.of(1970, 1, 1)),
                        tuple("Synthetic known profile", false, LocalDate.of(1980, 1, 1)),
                        tuple("Synthetic named newcomer", false, null));
    }

    @Test
    void equalFoldedNamesWithDifferentExactBirthDatesRemainDistinctWorkbookPeople() throws Exception {
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("EARLIER", profile("Đặng Văn An", "1940-01-01"));
        people.put("LATER", profile("dang van an", "1980-01-01"));

        append(file(people, List.of()), 2, 0);

        assertThat(importedMembers()).extracting(FamilyMember::getFullName, FamilyMember::getDateOfBirth)
                .containsExactlyInAnyOrder(tuple("Đặng Văn An", LocalDate.of(1940, 1, 1)),
                        tuple("dang van an", LocalDate.of(1980, 1, 1)));
    }

    @Test
    void duplicateWorkbookKeysCannotOverwriteTheEarlierProfile() throws Exception {
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("FIRST", profile("Synthetic first profile", null));
        people.put("SECOND", profile("Synthetic second profile", null));
        byte[] bytes;
        try (var xlsx = new XSSFWorkbook(new ByteArrayInputStream(workbook.write(people, List.of())));
                var output = new ByteArrayOutputStream()) {
            xlsx.getSheet("Members").getRow(2).getCell(0).setCellValue("FIRST");
            xlsx.write(output);
            bytes = output.toByteArray();
        }

        rejectBoth(file(bytes), "Duplicate member key at row 3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALIVE_WITH_DEATH", "DEATH_BEFORE_BIRTH"})
    void invalidProfileSemanticsRejectTheWholeAppendBeforeAnyMemberIsWritten(String invalid) throws Exception {
        ObjectNode bad = profile("Synthetic invalid profile", "1980-01-01");
        if (invalid.equals("ALIVE_WITH_DEATH")) {
            bad.put("lifeStatus", "ALIVE").put("deathDate", "2020-01-01");
        } else {
            bad.put("deathDate", "1970-01-01");
        }
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("VALID", profile("Synthetic valid earlier row", null));
        people.put("INVALID", bad);

        rejectBoth(file(people, List.of()), "Invalid profile at Members row 3");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADOPTIVE", "LEGAL"})
    void nonBiologicalParentImportsItsEpisodeWithoutInventingAPartner(String kind) throws Exception {
        ObjectNode facts = parentFacts(kind, "ACCEPTED").put("episode", "PLACEMENT-1");
        var input = file(twoPeople(), List.of(relation("PARENT", "CHILD", facts)));

        append(input, 2, 1);

        FamilyRelationship written = onlyRelationship();
        assertThat(written.getRelationshipType()).isEqualTo(RelationshipType.PARENT_CHILD);
        assertThat(written.getParentageKind()).isEqualTo(ParentageKind.valueOf(kind));
        assertThat(written.getStatus()).isEqualTo(RelationshipStatus.ACCEPTED);
        assertThat(written.getEpisode()).isEqualTo("PLACEMENT-1");
        assertThat(written.getPartnershipState()).isNull();
        assertThat(written.getFromMember().getFullName()).isEqualTo("Synthetic parent");
        assertThat(written.getToMember().getFullName()).isEqualTo("Synthetic child");
        assertThat(written.getCanonicalKey()).isEqualTo("PARENT_CHILD:" + written.getFromMember().getId()
                + ":" + written.getToMember().getId() + ":" + kind + ":PLACEMENT-1");
    }

    @ParameterizedTest
    @ValueSource(strings = {"SPOUSE", "PARTNER", "ADOPTIVE", "LEGAL"})
    void partnershipsAndNonBiologicalParentageRequireAnExplicitEpisode(String kind) throws Exception {
        ObjectNode facts;
        if (kind.equals("SPOUSE") || kind.equals("PARTNER")) {
            facts = partnership(kind);
            facts.remove("episode");
        } else {
            facts = parentFacts(kind, "ACCEPTED");
        }

        rejectBoth(file(twoPeople(), List.of(relation("PARENT", "CHILD", facts))),
                "Invalid relationship at row 2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"BIOLOGICAL", "SIBLING_ASSERTION"})
    void episodesCannotBeAttachedToBiologicalOrSiblingFacts(String kind) throws Exception {
        ObjectNode facts = kind.equals("BIOLOGICAL") ? parentFacts(kind, "PROPOSED")
                : json.createObjectNode().put("relationshipType", kind).put("sourceNote", "Synthetic source");
        facts.put("episode", "INAPPLICABLE-EPISODE");

        rejectBoth(file(twoPeople(), List.of(relation("PARENT", "CHILD", facts))),
                "Invalid relationship at row 2");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROPOSED", "DISPUTED", "REJECTED"})
    void unconfirmedBiologicalParentRemainsUnconfirmedWithoutInventedFamilyEdges(String status) throws Exception {
        var input = file(twoPeople(), List.of(relation("PARENT", "CHILD", parentFacts("BIOLOGICAL", status))));

        append(input, 2, 1);

        FamilyRelationship written = onlyRelationship();
        assertThat(written.getRelationshipType()).isEqualTo(RelationshipType.PARENT_CHILD);
        assertThat(written.getParentageKind()).isEqualTo(ParentageKind.BIOLOGICAL);
        assertThat(written.getStatus()).isEqualTo(RelationshipStatus.valueOf(status));
        assertThat(written.getCanonicalKey()).isNull();
        assertThat(written.getEpisode()).isNull();
        assertThat(written.getFromMember().getFullName()).isEqualTo("Synthetic parent");
        assertThat(written.getToMember().getFullName()).isEqualTo("Synthetic child");
    }

    @ParameterizedTest
    @ValueSource(strings = {"PROPOSED_SECOND_PARENT", "ADOPTIVE_SECOND_PARENT", "DIFFERENT_CHILD", "UNRELATED_PARTNERSHIP"})
    void unrelatedFactsCannotCompleteAnAcceptedBiologicalFamily(String missing) throws Exception {
        var rows = new ArrayList<GenealogyExcelWorkbook.RelationRow>();
        rows.add(relation("FATHER", "CHILD", parentFacts("BIOLOGICAL", "ACCEPTED")));
        ObjectNode mother = parentFacts("BIOLOGICAL", "ACCEPTED").put("parentRole", "MOTHER");
        if (missing.equals("PROPOSED_SECOND_PARENT")) {
            mother.put("status", "PROPOSED");
        } else if (missing.equals("ADOPTIVE_SECOND_PARENT")) {
            mother.put("parentageKind", "ADOPTIVE").put("episode", "PLACEMENT-1");
        }
        rows.add(relation("MOTHER", missing.equals("DIFFERENT_CHILD") ? "OTHER_CHILD" : "CHILD", mother));
        rows.add(relation("FATHER", missing.equals("UNRELATED_PARTNERSHIP") ? "OTHER_PARENT" : "MOTHER",
                partnership("SPOUSE")));

        rejectBoth(file(family(), rows),
                "Accepted biological parent requires both explicit parents and their partnership");
    }

    @Test
    void acceptedPartnerAndBothExplicitParentsWorkAlongsideUnrelatedPartnerships() throws Exception {
        var rows = List.of(
                relation("FATHER", "OTHER_PARENT", partnership("SPOUSE")),
                relation("MOTHER", "OTHER_PARENT", partnership("PARTNER")),
                relation("FATHER", "MOTHER", partnership("PARTNER")),
                relation("FATHER", "CHILD", parentFacts("BIOLOGICAL", "ACCEPTED")),
                relation("MOTHER", "CHILD", parentFacts("BIOLOGICAL", "ACCEPTED").put("parentRole", "MOTHER")));

        append(file(family(), rows), 5, 5);

        var written = treeRelationships();
        assertThat(written).hasSize(5);
        assertThat(written.stream().filter(edge -> edge.getRelationshipType() == RelationshipType.PARENT_CHILD).toList())
                .extracting(edge -> edge.getFromMember().getFullName(), edge -> edge.getToMember().getFullName())
                .containsExactlyInAnyOrder(tuple("Synthetic father", "Synthetic child"),
                        tuple("Synthetic mother", "Synthetic child"));
        assertThat(written.stream().filter(edge -> edge.getRelationshipType() == RelationshipType.PARTNER).toList()).hasSize(2);
        assertThat(written).allSatisfy(edge -> assertThat(edge.getStatus()).isEqualTo(RelationshipStatus.ACCEPTED));
    }

    @Test
    void siblingAssertionDefaultsToAcceptedAndNormalizesActualIdsWithoutChangingItsFacts() throws Exception {
        ObjectNode facts = json.createObjectNode().put("relationshipType", "SIBLING_ASSERTION")
                .put("visibility", "RESTRICTED").put("sourceNote", "  Synthetic sibling source  ");

        append(file(twoPeople(), List.of(relation("CHILD", "PARENT", facts))), 2, 1);

        FamilyRelationship written = onlyRelationship();
        assertThat(written.getRelationshipType()).isEqualTo(RelationshipType.SIBLING_ASSERTION);
        assertThat(written.getStatus()).isEqualTo(RelationshipStatus.ACCEPTED);
        assertThat(written.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
        assertThat(written.getSourceNote()).isEqualTo("Synthetic sibling source");
        assertThat(written.getFromMember().getId()).isPositive().isLessThan(written.getToMember().getId());
        assertThat(List.of(written.getFromMember().getFullName(), written.getToMember().getFullName()))
                .containsExactlyInAnyOrder("Synthetic parent", "Synthetic child");
        assertThat(written.getCanonicalKey()).isEqualTo("SIBLING_ASSERTION:"
                + written.getFromMember().getId() + ":" + written.getToMember().getId());
    }

    @Test
    void reversedSiblingRowsCannotCreateTheSameAssertionTwice() throws Exception {
        ObjectNode facts = json.createObjectNode().put("relationshipType", "SIBLING_ASSERTION")
                .put("sourceNote", "Synthetic sibling source");

        rejectBoth(file(twoPeople(), List.of(relation("PARENT", "CHILD", facts),
                relation("CHILD", "PARENT", facts))), "Duplicate relationship at row 3");
    }

    @Test
    void completedReceiptReplayRemainsBoundToItsOriginalActorAfterOwnershipTransfer() throws Exception {
        var input = file(Map.of("PERSON", profile("Synthetic replay profile", null)), List.of());
        JsonNode prepared = preview(input, owner, 200).path("data");
        String key = "excel-actor-binding-01";
        JsonNode first = confirm(input, prepared, key, owner, 200).path("data");
        var currentClan = clans.findById(clan.getId()).orElseThrow();
        currentClan.setOwner(reader);
        clans.saveAndFlush(currentClan);
        JsonNode before = protectedState();

        assertError(confirm(input, prepared, key, owner, 403), 403, "ACCESS_DENIED",
                "Clan management is unavailable for this account");
        assertError(confirm(input, prepared, key, reader, 409), 409, "EXCEL_IMPORT_CONFLICT",
                "Idempotency key already used");

        assertThat(protectedState()).isEqualTo(before);
        var receipt = imports.findByTreeIdAndIdempotencyKey(tree.getId(), key).orElseThrow();
        assertThat(receipt.getId()).isEqualTo(first.path("importId").asLong());
        assertThat(receipt.getActorUserId()).isEqualTo(owner.getId());
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(reader.getId());
    }

    @Test
    void completedReceiptReplayRequiresTheOriginalPreviewVersion() throws Exception {
        var input = file(Map.of("PERSON", profile("Synthetic version-bound replay", null)), List.of());
        JsonNode prepared = preview(input, owner, 200).path("data");
        String key = "excel-version-binding-01";
        JsonNode first = confirm(input, prepared, key, owner, 200).path("data");
        ObjectNode changedVersion = prepared.deepCopy();
        changedVersion.put("treeVersion", prepared.path("treeVersion").asLong() + 1);
        JsonNode before = protectedState();

        assertError(confirm(input, changedVersion, key, owner, 409), 409, "EXCEL_IMPORT_CONFLICT",
                "Idempotency key already used");
        assertThat(confirm(input, prepared, key, owner, 200).path("data")).isEqualTo(first);

        assertThat(protectedState()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"template", "export", "preview", "confirm"})
    void memberProfileManagerCannotUseOwnerOnlyExcelOperations(String operation) throws Exception {
        ClanRole manager = roles.saveAndFlush(ClanRole.builder().clan(clan)
                .code(ClanRoleType.CLAN_MANAGER).name("Synthetic manager").build());
        var membership = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
        membership.setRole(manager);
        memberships.saveAndFlush(membership);
        var input = file(Map.of("PERSON", profile("Synthetic manager append", null)), List.of());
        JsonNode prepared = preview(input, owner, 200).path("data");
        JsonNode before = protectedState();
        JsonNode response;
        if (operation.equals("template") || operation.equals("export")) {
            var result = mvc.perform(get(treeBase() + "/excel/" + operation)
                            .header("Authorization", bearer(reader)))
                    .andExpect(status().isForbidden()).andReturn().getResponse();
            response = json.readTree(result.getContentAsString());
        } else if (operation.equals("preview")) {
            response = preview(input, reader, 403);
        } else {
            response = confirm(input, prepared, "excel-manager-denied-01", reader, 403);
        }

        assertError(response, 403, "ACCESS_DENIED", "Clan management is unavailable for this account");
        assertThat(protectedState()).isEqualTo(before);
    }

    @Test
    void aNewClanDuplicateAfterPreviewBlocksConfirmationWithoutCreatingAReceipt() throws Exception {
        var input = file(Map.of("PERSON", profile("Synthetic late duplicate", "1980-01-01")), List.of());
        JsonNode prepared = preview(input, owner, 200).path("data");
        FamilyMember late = newMember(newTree(clan), "Synthetic late duplicate");
        late.setBirthDate(GenealogyDate.exact(LocalDate.of(1980, 1, 1)));
        late.setDateOfBirth(LocalDate.of(1980, 1, 1));
        members.saveAndFlush(late);
        assertThat(trees.findById(tree.getId()).orElseThrow().getVersion()).isEqualTo(prepared.path("treeVersion").asLong());
        JsonNode before = protectedState();

        assertError(confirm(input, prepared, "excel-late-duplicate-01", owner, 409),
                409, "EXCEL_IMPORT_CONFLICT", "Potential duplicate member already exists in clan");

        assertThat(protectedState()).isEqualTo(before);
        assertThat(imports.findByTreeIdAndIdempotencyKey(tree.getId(), "excel-late-duplicate-01")).isEmpty();
    }

    @Test
    void relationshipAuditFailureRollsBackFlushedMembersAliasesAndEdgesAndTheSameCommandCanRetry() throws Exception {
        Map<String, ObjectNode> people = twoPeople();
        people.get("PARENT").putArray("names").addObject().put("value", "Synthetic append alias")
                .put("nameType", "ALIAS").put("visibility", "MEMBERS_ONLY");
        ObjectNode facts = parentFacts("ADOPTIVE", "ACCEPTED").put("episode", "PLACEMENT-ROLLBACK");
        var input = file(people, List.of(relation("PARENT", "CHILD", facts)));
        JsonNode prepared = preview(input, owner, 200).path("data");
        String key = "excel-flushed-rollback-01";
        JsonNode before = protectedState();
        JsonNode authority = authorityState();
        AtomicBoolean observedFlushedRows = new AtomicBoolean();
        doAnswer(invocation -> {
            assertThat(jdbc.queryForObject("select count(*) from family_members where family_tree_id=?",
                    Long.class, tree.getId())).isEqualTo(3L);
            assertThat(jdbc.queryForObject("select count(*) from family_relationships where family_tree_id=?",
                    Long.class, tree.getId())).isEqualTo(1L);
            assertThat(jdbc.queryForObject("select count(*) from member_names n join family_members m "
                            + "on m.id=n.member_id where m.family_tree_id=? and n.name_value=?",
                    Long.class, tree.getId(), "Synthetic append alias")).isEqualTo(1L);
            observedFlushedRows.set(true);
            throw new GenealogyException("EXCEL_TEST_RELATIONSHIP_AUDIT", "Synthetic relationship audit failure",
                    HttpStatus.CONFLICT);
        }).doCallRealMethod().when(audit).record(any(FamilyTree.class), eq("CREATE"), eq("RELATIONSHIP"),
                anyLong(), isNull(), anyLong());

        assertError(confirm(input, prepared, key, owner, 409), 409, "EXCEL_TEST_RELATIONSHIP_AUDIT",
                "Synthetic relationship audit failure");

        assertThat(observedFlushedRows).isTrue();
        assertThat(protectedState()).isEqualTo(before);
        assertThat(imports.findByTreeIdAndIdempotencyKey(tree.getId(), key)).isEmpty();

        JsonNode saved = confirm(input, prepared, key, owner, 200).path("data");

        assertThat(saved.path("members").asInt()).isEqualTo(2);
        assertThat(saved.path("relationships").asInt()).isEqualTo(1);
        assertThat(saved.path("treeVersion").asLong())
                .isEqualTo(trees.findById(tree.getId()).orElseThrow().getVersion());
        assertThat(importedMembers()).extracting(FamilyMember::getFullName)
                .containsExactlyInAnyOrder("Synthetic parent", "Synthetic child");
        FamilyRelationship written = onlyRelationship();
        assertThat(written.getEpisode()).isEqualTo("PLACEMENT-ROLLBACK");
        assertThat(written.getParentageKind()).isEqualTo(ParentageKind.ADOPTIVE);
        assertThat(written.getStatus()).isEqualTo(RelationshipStatus.ACCEPTED);
        assertThat(written.getFromMember().getFullName()).isEqualTo("Synthetic parent");
        assertThat(written.getToMember().getFullName()).isEqualTo("Synthetic child");
        assertThat(rows("select name_value, name_type from member_names where member_id=?", written.getFromMember().getId()))
                .isEqualTo(json.createArrayNode().add(json.createObjectNode().put("name_value", "Synthetic append alias")
                        .put("name_type", "ALIAS")));
        var receipt = imports.findByTreeIdAndIdempotencyKey(tree.getId(), key).orElseThrow();
        assertThat(receipt.getId()).isEqualTo(saved.path("importId").asLong());
        assertThat(receipt.getActorUserId()).isEqualTo(owner.getId());
        assertThat(receipt.getImportedMemberCount()).isEqualTo(2);
        assertThat(receipt.getImportedRelationshipCount()).isEqualTo(1);
        assertThat(receipt.getStatus()).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("select count(*) from modification_histories where family_tree_id=?",
                Long.class, tree.getId())).isEqualTo(4L);
        assertThat(authorityState()).isEqualTo(authority);
        assertThat(rows("select * from family_members where id=?", member.getId()).get(0))
                .isEqualTo(before.path("members").get(0));
    }

    private ObjectNode profile(String name, String birth) {
        ObjectNode value = json.createObjectNode().put("fullName", name)
                .put("lifeStatus", "UNKNOWN").put("visibility", "MEMBERS_ONLY");
        if (birth != null) {
            value.put("birthDate", birth);
        }
        return value;
    }

    private Map<String, ObjectNode> twoPeople() {
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("PARENT", profile("Synthetic parent", "1970-01-01"));
        people.put("CHILD", profile("Synthetic child", "2000-01-01"));
        return people;
    }

    private Map<String, ObjectNode> family() {
        Map<String, ObjectNode> people = new LinkedHashMap<>();
        people.put("FATHER", profile("Synthetic father", "1970-01-01"));
        people.put("MOTHER", profile("Synthetic mother", "1972-01-01"));
        people.put("CHILD", profile("Synthetic child", "2000-01-01"));
        people.put("OTHER_PARENT", profile("Synthetic other parent", "1968-01-01"));
        people.put("OTHER_CHILD", profile("Synthetic other child", "2002-01-01"));
        return people;
    }

    private ObjectNode parentFacts(String kind, String status) {
        return json.createObjectNode().put("relationshipType", "PARENT_CHILD")
                .put("parentageKind", kind).put("parentRole", "FATHER")
                .put("status", status).put("sourceNote", "Synthetic parent source");
    }

    private ObjectNode partnership(String type) {
        return json.createObjectNode().put("relationshipType", type).put("status", "ACCEPTED")
                .put("partnershipState", "ACTIVE").put("episode", "UNION-1")
                .put("sourceNote", "Synthetic partnership source");
    }

    private GenealogyExcelWorkbook.RelationRow relation(String from, String to, ObjectNode facts) {
        return new GenealogyExcelWorkbook.RelationRow(0, from, to, facts);
    }

    private MockMultipartFile file(Map<String, ObjectNode> people, List<GenealogyExcelWorkbook.RelationRow> edges) {
        return file(workbook.write(people, edges));
    }

    private MockMultipartFile file(byte[] bytes) {
        return new MockMultipartFile("file", "decisions.xlsx", "application/octet-stream", bytes);
    }

    private JsonNode preview(MockMultipartFile input, User actor, int expected) throws Exception {
        var response = mvc.perform(multipart(treeBase() + "/excel/preview").file(input)
                        .header("Authorization", bearer(actor)))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsString());
    }

    private JsonNode confirm(MockMultipartFile input, JsonNode prepared, String key, User actor, int expected)
            throws Exception {
        var response = mvc.perform(multipart(treeBase() + "/excel/confirm").file(input)
                        .param("expectedTreeVersion", prepared.path("treeVersion").asText())
                        .param("previewHash", prepared.path("previewHash").asText())
                        .param("idempotencyKey", key).header("Authorization", bearer(actor)))
                .andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsString());
    }

    private void rejectBoth(MockMultipartFile input, String message) throws Exception {
        JsonNode before = protectedState();
        assertError(preview(input, owner, 400), 400, "BAD_REQUEST", message);
        assertThat(protectedState()).isEqualTo(before);
        ObjectNode untrustedPreview = json.createObjectNode()
                .put("treeVersion", trees.findById(tree.getId()).orElseThrow().getVersion())
                .put("previewHash", "a".repeat(64));
        assertError(confirm(input, untrustedPreview, "excel-rejected-append-01", owner, 400),
                400, "BAD_REQUEST", message);
        assertThat(protectedState()).isEqualTo(before);
    }

    private void assertError(JsonNode response, int status, String code, String message) {
        assertThat(response.path("status").asInt()).isEqualTo(status);
        assertThat(response.path("errorCode").asText()).isEqualTo(code);
        assertThat(response.path("message").asText()).isEqualTo(message);
        assertThat(response.hasNonNull("data")).isFalse();
    }

    private JsonNode append(MockMultipartFile input, int expectedMembers, int expectedRelationships) throws Exception {
        JsonNode before = protectedState();
        JsonNode authority = authorityState();
        long count = members.countByFamilyTreeClanId(clan.getId());
        long relationshipCount = treeRelationships().size();
        JsonNode prepared = preview(input, owner, 200).path("data");
        assertThat(prepared.path("members").asInt()).isEqualTo(expectedMembers);
        assertThat(prepared.path("relationships").asInt()).isEqualTo(expectedRelationships);
        assertThat(protectedState()).isEqualTo(before);

        JsonNode saved = confirm(input, prepared, "excel-permitted-append-01", owner, 200).path("data");

        assertThat(saved.path("treeId").asLong()).isEqualTo(tree.getId());
        assertThat(saved.path("members").asInt()).isEqualTo(expectedMembers);
        assertThat(saved.path("relationships").asInt()).isEqualTo(expectedRelationships);
        assertThat(saved.path("treeVersion").asLong()).isEqualTo(trees.findById(tree.getId()).orElseThrow().getVersion());
        assertThat(members.countByFamilyTreeClanId(clan.getId())).isEqualTo(count + expectedMembers);
        assertThat(treeRelationships()).hasSize(Math.toIntExact(relationshipCount + expectedRelationships));
        assertThat(authorityState()).isEqualTo(authority);
        for (JsonNode original : before.path("members")) {
            assertThat(rows("select * from family_members where id=?", original.path("id").asLong()).get(0))
                    .isEqualTo(original);
        }
        var receipt = imports.findByTreeIdAndIdempotencyKey(tree.getId(), "excel-permitted-append-01").orElseThrow();
        assertThat(receipt.getId()).isEqualTo(saved.path("importId").asLong());
        assertThat(receipt.getActorUserId()).isEqualTo(owner.getId());
        assertThat(receipt.getImportedMemberCount()).isEqualTo(expectedMembers);
        assertThat(receipt.getImportedRelationshipCount()).isEqualTo(expectedRelationships);
        assertThat(receipt.getStatus()).isEqualTo("COMPLETED");
        assertThat(jdbc.queryForObject("select count(*) from modification_histories where family_tree_id=? "
                        + "and action_type='CREATE' and entity_type='MEMBER'", Long.class, tree.getId()))
                .isEqualTo((long) expectedMembers);
        assertThat(jdbc.queryForObject("select count(*) from modification_histories where family_tree_id=? "
                        + "and action_type='CREATE' and entity_type='RELATIONSHIP'", Long.class, tree.getId()))
                .isEqualTo((long) expectedRelationships);
        assertThat(jdbc.queryForObject("select count(*) from modification_histories where family_tree_id=? "
                        + "and action_type='IMPORT' and entity_type='GENEALOGY_EXCEL' and actor_id=? and entity_id=?",
                        Long.class, tree.getId(), owner.getId(), receipt.getId())).isEqualTo(1L);
        return saved;
    }

    private List<FamilyMember> importedMembers() {
        return members.findByFamilyTreeId(tree.getId(), PageRequest.of(0, 100)).getContent().stream()
                .filter(person -> !person.getId().equals(member.getId())).toList();
    }

    private List<FamilyRelationship> treeRelationships() {
        return relationships.findAll((root, query, cb) -> cb.equal(root.get("familyTree").get("id"), tree.getId()),
                PageRequest.of(0, 100)).getContent();
    }

    private FamilyRelationship onlyRelationship() {
        var written = treeRelationships();
        assertThat(written).hasSize(1);
        return written.get(0);
    }

    private ObjectNode authorityState() {
        ObjectNode state = json.createObjectNode();
        state.set("clan", rows("select * from clans where id=?", clan.getId()));
        state.set("memberships", rows("select * from clan_memberships where clan_id=? order by id", clan.getId()));
        state.set("roles", rows("select * from clan_roles where clan_id=? order by id", clan.getId()));
        return state;
    }

    private JsonNode protectedState() {
        ObjectNode state = authorityState();
        state.set("trees", rows("select * from family_trees where clan_id=? order by id", clan.getId()));
        state.set("members", rows("select m.* from family_members m join family_trees t on t.id=m.family_tree_id "
                + "where t.clan_id=? order by m.id", clan.getId()));
        state.set("relationships", rows("select r.* from family_relationships r "
                + "join family_trees t on t.id=r.family_tree_id where t.clan_id=? order by r.id", clan.getId()));
        state.set("names", rows("select n.* from member_names n join family_members m on m.id=n.member_id "
                + "join family_trees t on t.id=m.family_tree_id where t.clan_id=? order by n.id", clan.getId()));
        state.set("imports", rows("select * from genealogy_excel_imports where clan_id=? order by id", clan.getId()));
        state.set("histories", rows("select h.* from modification_histories h "
                + "join family_trees t on t.id=h.family_tree_id where t.clan_id=? order by h.id", clan.getId()));
        return state;
    }

    private JsonNode rows(String sql, Object... arguments) {
        var result = json.createArrayNode();
        for (Map<String, Object> row : jdbc.queryForList(sql, arguments)) {
            ObjectNode record = result.addObject();
            row.forEach((column, value) -> record.set(column.toLowerCase(Locale.ROOT), json.valueToTree(value)));
        }
        return result;
    }
}
