package com.company.project.module.familytree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.company.project.module.familytree.support.VietnameseNameNormalizer;

import jakarta.persistence.EntityManagerFactory;

import org.hibernate.SessionFactory;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * Opt-in with -Dtest=GenealogyBenchmark; never runs in the default suite. Synthetic data, isolated
 * PostgreSQL only.
 */
@SpringBootTest
@AutoConfigureMockMvc
class GenealogyBenchmark extends GenealogyTestFixture {
    @Autowired JdbcTemplate jdbc;
    @Autowired EntityManagerFactory emf;

    @Test
    void measureTenAndFiftyThousandProfiles() throws Exception {
        String database = jdbc.queryForObject("select current_database()", String.class);
        assertThat(database).startsWith("genealogy_");
        var report =
                new StringBuilder(
                        "# PostgreSQL genealogy benchmark\n\nDate: 2026-10-04. Synthetic balanced parent DAG, sequential HTTP through MockMvc + JWT. No remote services.\n\n");
        report.append("DB: ")
                .append(jdbc.queryForObject("select version()", String.class))
                .append("\nJava: ")
                .append(System.getProperty("java.version"))
                .append("; processors: ")
                .append(Runtime.getRuntime().availableProcessors())
                .append("\n\n");
        report.append(
                "| Nodes | Endpoint/query | Samples | p50 ms | p95 ms | Max SQL queries | Heap delta MiB | Result |\n|---:|---|---:|---:|---:|---:|---:|---|\n");
        for (int size : List.of(10_000, 50_000)) {
            var owner = newUser();
            var clan = newClan(owner);
            var tree = newTree(clan);
            try {
                jdbc.batchUpdate(
                        "insert into family_members(family_tree_id,full_name,folded_name,normalized_name,life_status,visibility,archived,unknown_name,version,erasure_pending,direct_identifiers_removed,created_at,updated_at) values(?,?,?,?, 'UNKNOWN','MEMBERS_ONLY',false,false,0,false,false,current_timestamp,current_timestamp)",
                        new BatchPreparedStatementSetter() {
                            public int getBatchSize() {
                                return size;
                            }

                            public void setValues(PreparedStatement ps, int i) throws SQLException {
                                String name = String.format(Locale.ROOT, "Nguyễn Văn %05d", i);
                                ps.setLong(1, tree.getId());
                                ps.setString(2, name);
                                ps.setString(3, name.toLowerCase(Locale.ROOT));
                                ps.setString(4, VietnameseNameNormalizer.search(name));
                            }
                        });
                var ids =
                        jdbc.queryForList(
                                "select id from family_members where family_tree_id=? order by id",
                                Long.class,
                                tree.getId());
                jdbc.batchUpdate(
                        "insert into family_relationships(family_tree_id,from_member_id,to_member_id,relationship_type,parentage_kind,parent_role,status,visibility,canonical_key,version,source_note,created_at,updated_at) values(?,?,?,'PARENT_CHILD','BIOLOGICAL','FATHER','ACCEPTED','MEMBERS_ONLY',?,0,'Synthetic fixture',current_timestamp,current_timestamp)",
                        new BatchPreparedStatementSetter() {
                            public int getBatchSize() {
                                return size - 1;
                            }

                            public void setValues(PreparedStatement ps, int i) throws SQLException {
                                long parent = ids.get(i / 2), child = ids.get(i + 1);
                                ps.setLong(1, tree.getId());
                                ps.setLong(2, parent);
                                ps.setLong(3, child);
                                ps.setString(
                                        4, "PARENT_CHILD:" + parent + ":" + child + ":BIOLOGICAL");
                            }
                        });
                jdbc.execute("analyze family_members");
                jdbc.execute("analyze family_relationships");
                String base = "/api/v1/family-trees/" + tree.getId(), auth = bearer(owner);
                for (String q : List.of("nguyen van 09999", "nguyen van", "")) {
                    measure(
                            report,
                            size,
                            "search q=" + (q.isEmpty() ? "empty" : q),
                            () ->
                                    mvc.perform(
                                                    get(base + "/members/search")
                                                            .header("Authorization", auth)
                                                            .param("q", q))
                                            .andReturn()
                                            .getResponse());
                }
                measure(
                        report,
                        size,
                        "kinship siblings",
                        () ->
                                mvc.perform(
                                                get(base + "/kinship")
                                                        .header("Authorization", auth)
                                                        .param(
                                                                "fromMemberId",
                                                                ids.get(1).toString())
                                                        .param("toMemberId", ids.get(2).toString()))
                                        .andReturn()
                                        .getResponse());
                measure(
                        report,
                        size,
                        "kinship root to last",
                        () ->
                                mvc.perform(
                                                get(base + "/kinship")
                                                        .header("Authorization", auth)
                                                        .param(
                                                                "fromMemberId",
                                                                ids.get(0).toString())
                                                        .param(
                                                                "toMemberId",
                                                                ids.get(size - 1).toString()))
                                        .andReturn()
                                        .getResponse());
                var plans =
                        jdbc.queryForList(
                                "explain (analyze,buffers,format text) select id from family_members where family_tree_id=? and archived=false and normalized_name like '%nguyen%' and normalized_name like '%09999%' order by id limit 20",
                                String.class, tree.getId());
                report.append("\n<details><summary>EXPLAIN ")
                        .append(size)
                        .append(
                                " (representative predicate, not full Criteria ranking)</summary>\n\n```text\n")
                        .append(String.join("\n", plans))
                        .append("\n```\n</details>\n\n");
            } finally {
                jdbc.update(
                        "delete from family_relationships where family_tree_id=?", tree.getId());
                jdbc.update("delete from family_members where family_tree_id=?", tree.getId());
                trees.deleteById(tree.getId());
                clans.deleteById(clan.getId());
                users.deleteById(owner.getId());
            }
        }
        report.append(
                "\n3 warmup + 20 measured calls per case. SQL counts use Hibernate prepareStatementCount and include auth/scope/count. Heap delta is peak observed used-heap minus start without forced GC; not retained-memory measurement. 50k kinship must report SEARCH_LIMIT_REACHED under the declared 10k source-node cap. Run concurrent correctness tests separately; these latency values are single-client, not production capacity.\n");
        Files.createDirectories(Path.of("target"));
        Files.writeString(Path.of("target/genealogy-benchmark.md"), report);
    }

    @FunctionalInterface
    private interface Call {
        MockHttpServletResponse run() throws Exception;
    }

    private void measure(StringBuilder report, int size, String name, Call call) throws Exception {
        var stats = emf.unwrap(SessionFactory.class).getStatistics();
        stats.setStatisticsEnabled(true);
        for (int i = 0; i < 3; i++) {
            assertThat(call.run().getStatus()).isEqualTo(200);
        }
        List<Double> times = new ArrayList<>();
        long sql = 0, startHeap = usedHeap(), peak = startHeap;
        String result = "";
        for (int i = 0; i < 20; i++) {
            stats.clear();
            long start = System.nanoTime();
            var response = call.run();
            times.add((System.nanoTime() - start) / 1_000_000d);
            assertThat(response.getStatus()).isEqualTo(200);
            sql = Math.max(sql, stats.getPrepareStatementCount());
            peak = Math.max(peak, usedHeap());
            var data = json.readTree(response.getContentAsString()).get("data");
            result =
                    data.has("status")
                            ? data.get("status").asText()
                            : data.get("completeness").asText();
            if (size == 50_000 && name.startsWith("kinship")) {
                assertThat(result).isEqualTo("SEARCH_LIMIT_REACHED");
            }
        }
        Collections.sort(times);
        report.append(
                String.format(
                        Locale.ROOT,
                        "| %d | %s | 20 | %.1f | %.1f | %d | %.1f | %s |%n",
                        size,
                        name,
                        times.get(9),
                        times.get(18),
                        sql,
                        (peak - startHeap) / 1048576d,
                        result));
        stats.setStatisticsEnabled(false);
    }

    private long usedHeap() {
        return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory();
    }
}
