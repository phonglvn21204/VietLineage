package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeout;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.util.Map;

@Tag("postgres-concurrency")
@SpringBootTest(properties = "spring.datasource.hikari.connection-init-sql=SET statement_timeout='8s'")
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
class MemberPrivacyPostgresPerformanceIntegrationTest extends GenealogyTestFixture {
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @MockBean EvidenceFileStorage files;
    private User owner;
    private FamilyTree tree;
    private FamilyTree bulkTree;
    private FamilyMember member;

    @DynamicPropertySource
    static void requireOwnedPostgres(DynamicPropertyRegistry ignored) {
        String url = System.getenv("SPRING_DATASOURCE_URL");
        if (url == null || !url.matches(
                "jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(focused|full|fresh_full)")) {
            throw new IllegalStateException("An owned temporary PostgreSQL runner is required");
        }
    }

    @BeforeEach
    void setup() {
        assertThat(jdbc.queryForObject("show server_version_num", Integer.class))
                .isBetween(160000, 169999);
        assertThat(jdbc.queryForObject("show statement_timeout", String.class)).isEqualTo("8s");
        owner = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        bulkTree = newTree(clan);
        member = newMember(tree, "Synthetic privacy subject");
        tx.executeWithoutResult(s -> jdbc.update("""
                insert into family_members
                    (family_tree_id, full_name, version, life_status, visibility, archived,
                     unknown_name, erasure_pending, direct_identifiers_removed, created_at, updated_at)
                select ?, 'Synthetic filler ' || n, 0, 'UNKNOWN', 'MEMBERS_ONLY', false,
                       false, false, false, current_timestamp, current_timestamp
                from generate_series(1,10062) n
                """, bulkTree.getId()));
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        assertThat(bulkCount()).isEqualTo(10062);
    }

    @AfterEach
    void removeOnlyOwnedBulkFixture() {
        if (bulkTree != null) {
            // Refresh statistics only after the measured flow, then bound each FK-heavy cleanup.
            jdbc.execute("ANALYZE family_members");
            int deleted;
            do {
                deleted = tx.execute(s -> {
                    jdbc.execute("SET LOCAL statement_timeout='30s'");
                    return jdbc.update("""
                            delete from family_members where id in
                            (select id from family_members where family_tree_id=? order by id limit 500)
                            """, bulkTree.getId());
                });
            } while (deleted > 0);
        }
    }

    @Test
    void committedTenThousandUnrelatedProfilesDoNotMakeEmptyOrderScrubTimeOut() throws Exception {
        String base = "/api/v1/family-trees/" + tree.getId() + "/privacy-requests";
        JsonNode request = json.readTree(mvc.perform(post(base)
                        .header("Authorization", bearer(owner)).contentType("application/json")
                        .content(json.writeValueAsString(Map.of(
                                "memberId", member.getId(), "reason", "Synthetic removal"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray())
                .get("data");
        assertThat(jdbc.queryForObject("""
                select count(*) from sibling_order_assertions
                where parent_id=? or older_member_id=? or younger_member_id=?
                """, Long.class, member.getId(), member.getId(), member.getId())).isZero();
        long started = System.nanoTime();
        assertTimeout(Duration.ofSeconds(15), () -> {
            var response = mvc.perform(post(base + "/" + request.get("id").asLong() + "/process")
                            .header("Authorization", bearer(owner)).contentType("application/json")
                            .content(json.writeValueAsString(Map.of(
                                    "expectedVersion", request.get("version").asLong(),
                                    "expectedMemberVersion", request.get("memberVersion").asLong(),
                                    "externalCopiesHandled", true,
                                    "confirmation", "REMOVE_DIRECT_IDENTIFIERS"))))
                    .andExpect(status().isOk()).andReturn().getResponse();
            assertThat(json.readTree(response.getContentAsByteArray()).at("/data/status").asText())
                    .isEqualTo("COMPLETED");
        });
        System.out.println("PRIVACY_PERF_PROCESS_MS=" + Duration.ofNanos(System.nanoTime() - started).toMillis());
        assertThat(members.findById(member.getId()).orElseThrow().isDirectIdentifiersRemoved()).isTrue();
        assertThat(bulkCount()).isEqualTo(10062);
        assertThat(jdbc.queryForObject("""
                select count(*) from family_members where family_tree_id=?
                and (erasure_pending=true or direct_identifiers_removed=true)
                """, Long.class, bulkTree.getId())).isZero();
        verifyNoInteractions(files);
    }

    private long bulkCount() {
        return jdbc.queryForObject("select count(*) from family_members where family_tree_id=?",
                Long.class, bulkTree.getId());
    }
}
