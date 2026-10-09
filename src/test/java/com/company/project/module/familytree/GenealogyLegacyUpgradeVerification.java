package com.company.project.module.familytree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * Opt-in: run only after legacy-main-fixture.sql + upgrade/backfill/baseline in a disposable PG
 * database.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GenealogyLegacyUpgradeVerification extends GenealogyTestFixture {
    @Autowired JdbcTemplate jdbc;
    Long clan, tree, first, second, owner;

    @BeforeEach
    void setup() {
        assertThat(jdbc.queryForObject("select current_database()", String.class))
                .startsWith("genealogy_");
        clan =
                jdbc.queryForObject(
                        "select id from clans where code='UPGRADE_TEST_ONLY'", Long.class);
        tree =
                jdbc.queryForObject(
                        "select id from family_trees where clan_id=? and name='Migration first'",
                        Long.class,
                        clan);
        first =
                jdbc.queryForObject(
                        "select id from family_members where family_tree_id=? and full_name='Đỗ Ánh'",
                        Long.class,
                        tree);
        second =
                jdbc.queryForObject(
                        "select id from family_members where family_tree_id=? and full_name<>'Đỗ Ánh'",
                        Long.class,
                        tree);
        owner = jdbc.queryForObject("select owner_id from clans where id=?", Long.class, clan);
    }

    @Test
    void legacyDataAndExactSourceDatesRemainAndUnicodeBackfillIsSearchable() throws Exception {
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from family_members m join family_trees t on t.id=m.family_tree_id where t.clan_id=?",
                                Long.class,
                                clan))
                .isEqualTo(3L);
        var values =
                jdbc.queryForMap(
                        "select birth_year,birth_month,birth_day,birth_calendar,birth_precision,visibility,normalized_name,normalized_hometown from family_members where id=?",
                        first);
        assertThat(values)
                .containsEntry("birth_year", 1900)
                .containsEntry("birth_month", 1)
                .containsEntry("birth_day", 2)
                .containsEntry("birth_calendar", "SOLAR")
                .containsEntry("birth_precision", "DAY")
                .containsEntry("visibility", "RESTRICTED")
                .containsEntry("normalized_name", "do anh")
                .containsEntry("normalized_hometown", "dak lak");
        assertThat(
                        jdbc.queryForObject(
                                "select life_status from family_members where id=?",
                                String.class,
                                second))
                .isEqualTo("DECEASED");
        mvc.perform(
                        get(base() + "/members/search")
                                .header("Authorization", auth())
                                .param("q", "do anh"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content[0].id").value(first));
    }

    @Test
    void fourLegacyStatementsIncludingCrossTreeAndSelfStayQuarantined() throws Exception {
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from family_relationships where from_member_id in (?,?)",
                                Long.class,
                                first,
                                second))
                .isEqualTo(4L);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from family_relationships where from_member_id in (?,?) and status='DISPUTED' and visibility='RESTRICTED'",
                                Long.class,
                                first,
                                second))
                .isEqualTo(4L);
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from family_relationships where from_member_id=? and family_tree_id is null",
                                Long.class,
                                first))
                .isEqualTo(1L);
        mvc.perform(
                        get(base() + "/kinship")
                                .header("Authorization", auth())
                                .param("fromMemberId", first.toString())
                                .param("toMemberId", second.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("UNDETERMINED"));
    }

    @Test
    void legacyAccountFileAndJsonAreNeverAutomaticallyTrusted() throws Exception {
        mvc.perform(get("/api/v1/family-members/" + first).header("Authorization", auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.userId").doesNotExist());
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from member_account_links where member_id=?",
                                Long.class,
                                first))
                .isZero();
        Long source =
                jdbc.queryForObject(
                        "select id from source_evidences where family_member_id=?",
                        Long.class,
                        first);
        mvc.perform(get(base() + "/evidence/" + source).header("Authorization", auth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileState").value("LEGACY_UNVERIFIED"))
                .andExpect(jsonPath("$.data.fileUrl").doesNotExist());
        mvc.perform(
                        get(base() + "/evidence/" + source + "/download-url")
                                .header("Authorization", auth()))
                .andExpect(status().isConflict());
        Long proposal =
                jdbc.queryForObject(
                        "select id from change_proposals where family_tree_id=?", Long.class, tree);
        mvc.perform(
                        post(base() + "/proposals/" + proposal + "/review")
                                .header("Authorization", auth())
                                .contentType("application/json")
                                .content(
                                        "{\"expectedVersion\":0,\"decision\":\"APPROVED\",\"comment\":\"Must not execute legacy JSON\"}"))
                .andExpect(status().isBadRequest());
        assertThat(
                        jdbc.queryForObject(
                                "select status from change_proposals where id=?",
                                String.class,
                                proposal))
                .isEqualTo("PENDING");
        assertThat(
                        jdbc.queryForObject(
                                "select description from source_evidences where id=?",
                                String.class,
                                source))
                .isEqualTo("Preserve this source");
    }

    private String base() {
        return "/api/v1/family-trees/" + tree;
    }

    private String auth() {
        return "Bearer " + tokens.generateAccessToken(owner);
    }
}
