package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.entity.SiblingOrderAssertion;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.repository.SiblingOrderAssertionRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.persistence.EntityManager;

import org.hibernate.Hibernate;
import org.hibernate.cfg.AvailableSettings;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.orm.jpa.HibernatePropertiesCustomizer;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;

@SpringBootTest
@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
@Import(MemberPrivacySiblingOrderIntegrationTest.SqlConfiguration.class)
class MemberPrivacySiblingOrderIntegrationTest extends GenealogyTestFixture {
    private static final String PRIVATE_NOTE = "Synthetic subject identifier in source note";
    @Autowired SiblingOrderAssertionRepository orders;
    @Autowired MemberNameRepository names;
    @Autowired JdbcTemplate jdbc;
    @Autowired TransactionTemplate tx;
    @Autowired EntityManager em;
    @Autowired QueryCapture capture;
    @MockBean EvidenceFileStorage files;
    private User owner;
    private FamilyTree tree;
    private FamilyMember member;

    @BeforeEach
    void setup() {
        owner = newUser();
        tree = newTree(newClan(owner));
        member = newMember(tree, "Synthetic privacy subject");
    }

    @AfterEach
    void cleanupOnlyOwnedAssertions() {
        capture.stop();
        if (tree != null) {
            jdbc.update("""
                    delete from sibling_order_assertions
                    where parent_id in (select id from family_members where family_tree_id=?)
                    """, tree.getId());
        }
    }

    @Test
    void allThreeRolesAreScrubbedOnceWithoutChangingUnrelatedOrdersOrProfiles() throws Exception {
        var a = newMember(tree, "Synthetic A");
        var b = newMember(tree, "Synthetic B");
        var c = newMember(tree, "Synthetic C");
        var d = newMember(tree, "Synthetic D");
        var e = newMember(tree, "Synthetic E");
        var f = newMember(tree, "Synthetic F");
        var incident = List.of(order(member, a, b), order(c, member, d), order(e, f, member));
        var control = order(c, a, b);
        var foreignTree = newTree(newClan(newUser()));
        var foreign = order(newMember(foreignTree, "Foreign parent"),
                newMember(foreignTree, "Foreign older"), newMember(foreignTree, "Foreign younger"));
        var request = request();
        capture.start();
        process(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        assertNarrowSelect();
        for (var original : incident) {
            var fresh = orders.findById(original.getId()).orElseThrow();
            assertThat(fresh.getSourceNote()).isNotEqualTo(PRIVATE_NOTE).isNotBlank();
            assertThat(fresh.getVisibility()).isEqualTo(GenealogyVisibility.RESTRICTED);
            assertThat(fresh.getVersion()).isEqualTo(original.getVersion() + 1);
            assertThat(fresh.getParent().getId()).isEqualTo(original.getParent().getId());
            assertThat(fresh.getOlderMember().getId()).isEqualTo(original.getOlderMember().getId());
            assertThat(fresh.getYoungerMember().getId()).isEqualTo(original.getYoungerMember().getId());
        }
        for (var original : List.of(control, foreign)) {
            var fresh = orders.findById(original.getId()).orElseThrow();
            assertThat(fresh.getSourceNote()).isEqualTo(PRIVATE_NOTE);
            assertThat(fresh.getVisibility()).isEqualTo(GenealogyVisibility.MEMBERS_ONLY);
            assertThat(fresh.getVersion()).isEqualTo(original.getVersion());
        }
        for (var original : List.of(a, b, c, d, e, f)) {
            var fresh = members.findById(original.getId()).orElseThrow();
            assertThat(fresh.getFullName()).isEqualTo(original.getFullName());
            assertThat(fresh.getVersion()).isEqualTo(original.getVersion());
        }
        assertThat(members.findById(member.getId()).orElseThrow().isDirectIdentifiersRemoved()).isTrue();
        verifyNoInteractions(files);
    }

    @Test
    void emptyOrderSetCompletesWithoutJoiningAnyMemberProfiles() throws Exception {
        var request = request();
        capture.start();
        process(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        assertNarrowSelect();
        verifyNoInteractions(files);
    }

    @Test
    void incidentPageCountAndContentUseTheSameOrPredicateWithoutDuplicatingLegacyRows() {
        var a = newMember(tree, "Synthetic A");
        var b = newMember(tree, "Synthetic B");
        var c = newMember(tree, "Synthetic C");
        var d = newMember(tree, "Synthetic D");
        var expected = List.of(order(member, member, a), order(b, member, c), order(d, a, member));
        order(b, a, c);
        capture.start();
        for (int page = 0; page < expected.size(); page++) {
            var result = orders.findIncidentToMember(member.getId(),
                    PageRequest.of(page, 1, Sort.by("id")));
            assertThat(result.getTotalElements()).isEqualTo(3);
            assertThat(result.getContent()).extracting(SiblingOrderAssertion::getId)
                    .containsExactly(expected.get(page).getId());
        }
        assertNarrowSelect();
    }

    @Test
    void ordinaryGraphReaderStillFetchesTheThreeRelatedProfiles() {
        var original = order(member, newMember(tree, "Synthetic older"), newMember(tree, "Synthetic younger"));
        tx.executeWithoutResult(s -> {
            em.clear();
            var result = orders.findAll((r, q, cb) -> cb.equal(r.get("id"), original.getId()),
                    PageRequest.of(0, 1)).getContent().get(0);
            assertThat(Hibernate.isInitialized(result.getParent())).isTrue();
            assertThat(Hibernate.isInitialized(result.getOlderMember())).isTrue();
            assertThat(Hibernate.isInitialized(result.getYoungerMember())).isTrue();
        });
    }

    @Test
    void exactTwentyThousandLimitKeepsAssertionsAndAdvancesTheirVersions() throws Exception {
        seedOrders(20_000);
        var request = request();
        capture.start();
        process(request).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("COMPLETED"));
        assertNarrowSelect();
        assertThat(orderCount("version=1 and visibility='RESTRICTED' and source_note<>?", PRIVATE_NOTE))
                .isEqualTo(20_000);
        assertThat(orderCount("1=1")).isEqualTo(20_000);
        verifyNoInteractions(files);
    }

    @Test
    void overLimitRetainsTheHoldAndRollsBackAliasAndAssertionScrubbing() throws Exception {
        names.saveAndFlush(MemberName.builder().member(member).value("Synthetic alias")
                .normalizedValue("synthetic alias").build());
        seedOrders(20_001);
        var request = request();
        capture.start();
        process(request).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("PRIVACY_REFERENCE_LIMIT"));
        assertNarrowSelect();
        var fresh = members.findById(member.getId()).orElseThrow();
        assertThat(fresh.isErasurePending()).isTrue();
        assertThat(fresh.isArchived()).isTrue();
        assertThat(fresh.isDirectIdentifiersRemoved()).isFalse();
        assertThat(fresh.getFullName()).isEqualTo(member.getFullName());
        assertThat(jdbc.queryForObject("select count(*) from member_names where member_id=?",
                Long.class, member.getId())).isEqualTo(1);
        assertThat(orderCount("version=0 and visibility='MEMBERS_ONLY' and source_note=?", PRIVATE_NOTE))
                .isEqualTo(20_001);
        assertThat(jdbc.queryForObject("select status from member_privacy_requests where id=?",
                String.class, request.get("id").asLong())).isEqualTo("PROCESSING");
        verifyNoInteractions(files);
    }

    private void seedOrders(int count) {
        List<Long> children = IntStream.range(0, 284)
                .mapToObj(i -> newMember(tree, "Synthetic child " + i).getId()).toList();
        List<Object[]> rows = IntStream.range(0, count).mapToObj(i -> new Object[] {
                member.getId(), children.get(i / 142), children.get(142 + i % 142), PRIVATE_NOTE
        }).toList();
        tx.executeWithoutResult(s -> jdbc.batchUpdate("""
                insert into sibling_order_assertions
                    (parent_id, older_member_id, younger_member_id, source_note, visibility,
                     version, created_at, updated_at)
                values (?, ?, ?, ?, 'MEMBERS_ONLY', 0, current_timestamp, current_timestamp)
                """, rows));
        assertThat(TransactionSynchronizationManager.isActualTransactionActive()).isFalse();
        assertThat(orderCount("1=1")).isEqualTo(count);
    }

    private long orderCount(String predicate, Object... values) {
        var args = new ArrayList<Object>();
        args.add(member.getId());
        args.addAll(List.of(values));
        return jdbc.queryForObject("select count(*) from sibling_order_assertions where parent_id=? and "
                + predicate, Long.class, args.toArray());
    }

    private SiblingOrderAssertion order(FamilyMember parent, FamilyMember older, FamilyMember younger) {
        return orders.saveAndFlush(SiblingOrderAssertion.builder().parent(parent).olderMember(older)
                .youngerMember(younger).sourceNote(PRIVATE_NOTE).build());
    }

    private JsonNode request() throws Exception {
        return json.readTree(mvc.perform(post(base()).header("Authorization", bearer(owner))
                        .contentType("application/json").content(json.writeValueAsString(Map.of(
                                "memberId", member.getId(), "reason", "Synthetic removal"))))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsByteArray()).get("data");
    }

    private ResultActions process(JsonNode request) throws Exception {
        return mvc.perform(post(base() + "/" + request.get("id").asLong() + "/process")
                .header("Authorization", bearer(owner)).contentType("application/json")
                .content(json.writeValueAsString(Map.of(
                        "expectedVersion", request.get("version").asLong(),
                        "expectedMemberVersion", request.get("memberVersion").asLong(),
                        "externalCopiesHandled", true, "confirmation", "REMOVE_DIRECT_IDENTIFIERS"))));
    }

    private String base() {
        return "/api/v1/family-trees/" + tree.getId() + "/privacy-requests";
    }

    private void assertNarrowSelect() {
        assertThat(capture.selects()).isNotEmpty().allSatisfy(sql ->
                assertThat(sql).doesNotContainPattern("(?i)\\bjoin\\b"));
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class SqlConfiguration {
        @Bean
        QueryCapture privacyQueryCapture() {
            return new QueryCapture();
        }

        @Bean
        HibernatePropertiesCustomizer privacyQueryInspection(QueryCapture capture) {
            return properties -> properties.put(AvailableSettings.STATEMENT_INSPECTOR, capture);
        }
    }

    static class QueryCapture implements StatementInspector {
        private final ThreadLocal<List<String>> selected = new ThreadLocal<>();

        void start() {
            selected.set(new ArrayList<>());
        }

        void stop() {
            selected.remove();
        }

        List<String> selects() {
            return List.copyOf(selected.get());
        }

        @Override
        public String inspect(String sql) {
            var current = selected.get();
            String normalized = sql.toLowerCase(Locale.ROOT);
            if (current != null && current.size() < 64 && normalized.startsWith("select ")
                    && normalized.contains(" from sibling_order_assertions ")) {
                current.add(sql);
            }
            return sql;
        }
    }
}
