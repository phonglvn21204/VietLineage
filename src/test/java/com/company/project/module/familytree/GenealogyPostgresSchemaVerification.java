package com.company.project.module.familytree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import java.sql.SQLException;
import java.util.List;

/**
 * Opt-in PostgreSQL schema checks. Run on a disposable fresh/upgrade DB with Hibernate validate.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GenealogyPostgresSchemaVerification extends GenealogyTestFixture {
    @Autowired JdbcTemplate jdbc;
    User owner;
    FamilyTree tree;
    FamilyMember father, anotherFather, child, foreign;

    @BeforeEach
    void setup() {
        assertThat(jdbc.queryForObject("select current_database()", String.class))
                .startsWith("genealogy_");
        owner = newUser();
        tree = newTree(newClan(owner));
        father = newMember(tree, "First");
        anotherFather = newMember(tree, "Second");
        child = newMember(tree, "Child");
        foreign = newMember(newTree(newClan(owner)), "Foreign");
    }

    @Test
    void databaseBlocksCompetingAcceptedBiologicalRoleButAllowsDisputedSources() {
        accepted(father, child, "FATHER", "one");
        assertSqlState(() -> accepted(anotherFather, child, "FATHER", "two"), "23505");
        jdbc.update(
                "insert into family_relationships(family_tree_id,from_member_id,to_member_id,relationship_type,parentage_kind,parent_role,status,visibility,version,created_at,updated_at) values(?,?,?,'PARENT_CHILD','BIOLOGICAL','FATHER','DISPUTED','RESTRICTED',0,now(),now())",
                tree.getId(),
                anotherFather.getId(),
                child.getId());
    }

    @Test
    void databaseBlocksCrossTreeEndpointsAndAcceptedLegacyTypes() {
        assertSqlState(() -> accepted(foreign, child, "UNSPECIFIED", "foreign"), "23503");
        assertSqlState(
                () ->
                        jdbc.update(
                                "insert into family_relationships(family_tree_id,from_member_id,to_member_id,relationship_type,status,visibility,canonical_key,source_note,version,created_at,updated_at) values(?,?,?,'ADOPTIVE_CHILD','ACCEPTED','RESTRICTED','legacy','source',0,now(),now())",
                                tree.getId(),
                                father.getId(),
                                child.getId()),
                "23514");
    }

    @Test
    void databaseBlocksCanonicalDuplicateAndSelfAcceptedButPreservesSelfQuarantine() {
        accepted(father, child, "UNSPECIFIED", "one");
        assertSqlState(() -> accepted(father, child, "UNSPECIFIED", "two"), "23505");
        assertSqlState(() -> accepted(father, father, "UNSPECIFIED", "self"), "23514");
        jdbc.update(
                "insert into family_relationships(from_member_id,to_member_id,relationship_type,status,visibility,version,created_at,updated_at) values(?,?,'SIBLING','DISPUTED','RESTRICTED',0,now(),now())",
                father.getId(),
                father.getId());
    }

    @Test
    void nullConfirmedSlotsRemainReusableAndMismatchedConsentFails() {
        for (int i = 0; i < 2; i++) {
            jdbc.update(
                    "insert into member_account_links(family_tree_id,member_id,target_user_id,proposed_by_id,status,version,created_at,updated_at) values(?,?,?,?,'PENDING',0,now(),now())",
                    tree.getId(),
                    father.getId(),
                    owner.getId(),
                    owner.getId());
        }
        assertSqlState(
                () ->
                        jdbc.update(
                                "insert into member_account_links(family_tree_id,member_id,target_user_id,proposed_by_id,status,version,confirmed_user_id,confirmed_member_id,created_at,updated_at) values(?,?,?,?,'CONFIRMED',0,?,?,now(),now())",
                                tree.getId(),
                                father.getId(),
                                owner.getId(),
                                owner.getId(),
                                owner.getId(),
                                child.getId()),
                "23514");
    }

    @Test
    void databaseDefaultsKinshipSettingsAndBlocksInvalidEnums() {
        Long treeId =
                jdbc.queryForObject(
                        "insert into family_trees(name,clan_id,created_at,updated_at) values('SQL defaults',?,now(),now()) returning id",
                        Long.class,
                        tree.getClan().getId());
        var defaults =
                jdbc.queryForMap(
                        "select kinship_policy,kinship_vocabulary,kinship_junior_address from family_trees where id=?",
                        treeId);
        assertThat(defaults)
                .containsEntry("kinship_policy", "DESCRIPTIVE")
                .containsEntry("kinship_vocabulary", "NORTHERN")
                .containsEntry("kinship_junior_address", "CHAU");

        for (var vocabulary : KinshipVocabulary.values()) {
            assertThat(
                            jdbc.update(
                                    "update family_trees set kinship_vocabulary=? where id=?",
                                    vocabulary.name(),
                                    treeId))
                    .isEqualTo(1);
        }
        for (var juniorAddress : KinshipJuniorAddress.values()) {
            assertThat(
                            jdbc.update(
                                    "update family_trees set kinship_junior_address=? where id=?",
                                    juniorAddress.name(),
                                    treeId))
                    .isEqualTo(1);
        }
        assertSqlState(
                () ->
                        jdbc.update(
                                "update family_trees set kinship_vocabulary='UNKNOWN_REGION' where id=?",
                                treeId),
                "23514");
        assertSqlState(
                () ->
                        jdbc.update(
                                "update family_trees set kinship_junior_address='UNKNOWN_ADDRESS' where id=?",
                                treeId),
                "23514");
        assertSqlState(
                () ->
                        jdbc.update(
                                "update family_trees set kinship_policy='UNKNOWN_POLICY' where id=?",
                                treeId),
                "23514");
        assertSqlState(
                () ->
                        jdbc.update(
                                "update family_trees set kinship_vocabulary=null where id=?", treeId),
                "23502");
        assertSqlState(
                () ->
                        jdbc.update(
                                "update family_trees set kinship_junior_address=null where id=?",
                                treeId),
                "23502");
    }

    @Test
    void databaseGuardsKinshipTermOwnershipKeysAndPlainTextLabels() {
        for (var term : KinshipTerm.values()) {
            insertKinshipTerm(tree.getId(), term.name(), "o");
        }
        assertThat(
                        jdbc.queryForObject(
                                "select count(*) from family_tree_kinship_terms where tree_id=?",
                                Integer.class,
                                tree.getId()))
                .isEqualTo(KinshipTerm.values().length);
        String termCode = KinshipTerm.PATERNAL_OLDER_SISTER.name();
        Long otherTreeId =
                jdbc.queryForObject(
                        "select family_tree_id from family_members where id=?",
                        Long.class,
                        foreign.getId());
        insertKinshipTerm(otherTreeId, termCode, "bá");
        assertSqlState(() -> insertKinshipTerm(tree.getId(), termCode, "cô"), "23505");
        assertSqlState(() -> insertKinshipTerm(-1L, termCode, "cô"), "23503");
        assertSqlState(() -> insertKinshipTerm(tree.getId(), "UNKNOWN_TERM", "cô"), "23514");
        assertSqlState(() -> insertKinshipTerm(tree.getId(), null, "cô"), "23502");

        assertThat(
                        jdbc.update(
                                "update family_tree_kinship_terms set label=? where tree_id=? and term_code=?",
                                "á".repeat(40),
                                tree.getId(),
                                termCode))
                .isEqualTo(1);
        for (String label : List.of("", "   ", "cô\n", "cô\t", "<b>cô</b>", "cô>")) {
            assertSqlState(
                    () ->
                            jdbc.update(
                                    "update family_tree_kinship_terms set label=? where tree_id=? and term_code=?",
                                    label,
                                    tree.getId(),
                                    termCode),
                    "23514");
        }
        assertSqlState(
                () ->
                        jdbc.update(
                                "update family_tree_kinship_terms set label=null where tree_id=? and term_code=?",
                                tree.getId(),
                                termCode),
                "23502");
        assertSqlState(
                () ->
                        jdbc.update(
                                "update family_tree_kinship_terms set label=? where tree_id=? and term_code=?",
                                "á".repeat(41),
                                tree.getId(),
                                termCode),
                "22001");
    }

    private void insertKinshipTerm(Long treeId, String termCode, String label) {
        jdbc.update(
                "insert into family_tree_kinship_terms(tree_id,term_code,label) values(?,?,?)",
                treeId,
                termCode,
                label);
    }

    private void accepted(FamilyMember from, FamilyMember to, String role, String canonical) {
        jdbc.update(
                "insert into family_relationships(family_tree_id,from_member_id,to_member_id,relationship_type,parentage_kind,parent_role,status,visibility,canonical_key,source_note,version,created_at,updated_at) values(?,?,?,'PARENT_CHILD','BIOLOGICAL',?,'ACCEPTED','MEMBERS_ONLY',?,'synthetic source',0,now(),now())",
                tree.getId(),
                from.getId(),
                to.getId(),
                role,
                canonical);
    }

    private void assertSqlState(Runnable action, String state) {
        var thrown = catchThrowable(action::run);
        assertThat(thrown).isInstanceOf(DataIntegrityViolationException.class);
        assertThat(((DataIntegrityViolationException) thrown).getMostSpecificCause())
                .isInstanceOf(SQLException.class);
        assertThat(
                        ((SQLException)
                                        ((DataIntegrityViolationException) thrown)
                                                .getMostSpecificCause())
                                .getSQLState())
                .isEqualTo(state);
    }
}
