package com.company.project.module.website;

import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.hibernate.resource.jdbc.spi.StatementInspector;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;

/** Explicit runner only; not part of default Surefire discovery. */
@Tag("website-load")
@ExtendWith(WebsiteLoadGuard.class)
@SpringBootTest(properties = {"spring.jpa.properties.hibernate.generate_statistics=true",
        "spring.jpa.properties.hibernate.session_factory.statement_inspector=com.company.project.module.website.WebsiteLoadVerification$Capture"})
@Timeout(300)
class WebsiteLoadVerification extends WebsiteSharingFixture {
    @Autowired private JdbcTemplate jdbc;
    @Autowired private EntityManagerFactory factory;
    @Autowired private DataSource dataSource;

    @ParameterizedTest
    @ValueSource(ints = {10000, 50000})
    void largeScopedListsAreOrderedCompleteAndBounded(int posts) throws Exception {
        Capture.SQL.clear();
        JsonNode website = site("PRIVATE");
        post("api-reviewed");
        long websiteId = website.path("id").asLong();
        // Bulk volume is a synthetic fixture, not a claim that clients can bypass publication review.
        seed(jdbc, websiteId, owner.getId(), posts);
        List<String> expected = jdbc.queryForList("select slug from posts where website_id=? and status='PUBLISHED' "
                + "and published_version=version order by published_at desc,id desc", String.class, websiteId);
        int visible = posts * 7 / 10 + 1;
        assertThat(expected).hasSize(visible);
        long versionSum = number("select sum(version) from posts where website_id=?", websiteId);
        List<Map<String, Object>> metrics = new ArrayList<>();
        measure(metrics, "member-first", () -> page(reader, web() + "/content/posts?size=20", visible, true));
        measure(metrics, "member-last", () -> page(reader, web() + "/content/posts?page=" + ((visible - 1) / 20) + "&size=20", visible, true));
        measure(metrics, "owner-first", () -> page(owner, web() + "/posts?size=20", posts * 9 / 10 + 1, false));
        measure(metrics, "owner-last", () -> page(owner, web() + "/posts?page=" + ((posts * 9 / 10) / 20) + "&size=20", posts * 9 / 10 + 1, false));
        measure(metrics, "member-page100", () -> page(reader, web() + "/content/posts?size=100", visible, true));
        plans(posts);

        List<String> seen = new ArrayList<>();
        for (int index = 0; index * 100 < visible; index++) {
            JsonNode result = page(reader, web() + "/content/posts?page=" + index + "&size=100", visible, true);
            result.path("content").forEach(row -> seen.add(row.path("slug").asText()));
        }
        assertThat(seen).containsExactlyElementsOf(expected);
        User outsider = newUser();
        send(outsider, "GET", web() + "/content/posts", null, 404);
        send(reader, "GET", web() + "/posts", null, 403);
        send(reader, "GET", web() + "/content/posts/synthetic-load-9", null, 404);
        assertThat(number("select sum(version) from posts where website_id=?", websiteId)).isEqualTo(versionSum);
        assertThat(number("select count(*) from posts where website_id=?", websiteId)).isEqualTo(posts + 1);
        Map<String, Object> report = Map.of("posts", posts + 1, "published", visible, "warmups", 3,
                "samples", 20, "pagingRows", seen.size(), "metrics", metrics, "failures", 0);
        Files.writeString(WebsiteLoadGuard.requireOwnedTarget().resolve("website-load-scale-" + posts + ".json"),
                json.writeValueAsString(report), StandardCharsets.UTF_8);
        System.out.println("WEBSITE LOAD SCALE " + json.writeValueAsString(report));
    }

    static void seed(JdbcTemplate jdbc, long website, long owner, int count) {
        jdbc.update("insert into posts(created_at,updated_at,website_id,author_id,title,slug,content,excerpt,status,version,"
                + "published_at,published_owner_id,published_audience_epoch,published_version) "
                + "select now(),now(),w.id,?,'Synthetic load article','synthetic-load-' || g,'Synthetic reviewed text','Synthetic excerpt',"
                + "case when g % 10 < 7 then 'PUBLISHED' when g % 10=7 then 'HIDDEN' when g % 10=8 then 'DRAFT' else 'DELETED' end,"
                + "1,timestamptz '2026-01-01',?,w.audience_epoch,1 from generate_series(1,?) g join clan_websites w on w.id=?",
                owner, owner, count, website);
        jdbc.execute("analyze posts");
        // Bulk-created small ACL tables may stay below autovacuum's analyze threshold.
        jdbc.execute("analyze users");
        jdbc.execute("analyze clans");
        jdbc.execute("analyze clan_websites");
        jdbc.execute("analyze clan_memberships");
    }

    private JsonNode page(User caller, String path, int total, boolean content) throws Exception {
        JsonNode result = send(caller, "GET", path, null, 200).path("data");
        assertThat(result.path("totalElements").asInt()).isEqualTo(total);
        assertThat(result.path("content").isArray()).isTrue();
        Set<String> allowed = content ? Set.of("slug", "title", "excerpt", "publishedAt")
                : Set.of("id", "slug", "title", "status", "version", "publishedAt");
        result.path("content").forEach(row -> row.fieldNames().forEachRemaining(field -> assertThat(allowed).contains(field)));
        return result;
    }

    private void measure(List<Map<String, Object>> rows, String label, Checked action) throws Exception {
        for (int index = 0; index < 3; index++) {
            action.run();
        }
        double[] times = new double[20];
        Statistics statistics = factory.unwrap(SessionFactory.class).getStatistics();
        long sql = statistics.getPrepareStatementCount();
        long entities = statistics.getEntityLoadCount();
        for (int index = 0; index < times.length; index++) {
            long start = System.nanoTime();
            action.run();
            times[index] = (System.nanoTime() - start) / 1_000_000.0;
        }
        double statements = (statistics.getPrepareStatementCount() - sql) / 20.0;
        double loaded = (statistics.getEntityLoadCount() - entities) / 20.0;
        assertThat(statements).as("bounded SQL, not per-post hydration").isLessThanOrEqualTo(20);
        assertThat(loaded).as("summary projections do not load every Post").isLessThanOrEqualTo(20);
        Arrays.sort(times);
        rows.add(Map.of("operation", label, "p50Ms", times[9], "p95Ms", times[18], "maxMs", times[19],
                "hibernateStatementsPerRequest", statements, "entityLoadsPerRequest", loaded));
    }

    private long number(String sql, Object... args) {
        return jdbc.queryForObject(sql, Long.class, args);
    }

    private interface Checked {
        void run() throws Exception;
    }

    private void plans(int posts) throws Exception {
        int serial = 0;
        for (String sql : Capture.SQL.keySet()) {
            if (!sql.contains("published_version") || !sql.contains("from posts ")) {
                continue;
            }
            try (var connection = dataSource.getConnection()) {
                connection.setAutoCommit(false);
                try (var statement = connection.prepareStatement("EXPLAIN (ANALYZE,BUFFERS,FORMAT JSON) " + sql)) {
                    int parameters = (int) sql.chars().filter(value -> value == '?').count();
                    boolean slice = !sql.startsWith("select count(");
                    for (int index = 1; index <= parameters; index++) {
                        long value = index == 1 ? clan.getId() : reader.getId();
                        if (slice && sql.contains("offset ?") && index == parameters - 1) {
                            value = 0;
                        } else if (slice && index == parameters) {
                            value = 100;
                        }
                        statement.setLong(index, value);
                    }
                    try (var rows = statement.executeQuery()) {
                        assertThat(rows.next()).isTrue();
                        String plan = rows.getString(1);
                        Files.writeString(WebsiteLoadGuard.requireOwnedTarget().resolve("website-plan-" + posts + "-" + (++serial) + ".json"),
                                json.writeValueAsString(Map.of("sqlTemplate", sql, "plan", json.readTree(plan))), StandardCharsets.UTF_8);
                    }
                } finally {
                    connection.rollback();
                }
            }
        }
    }

    public static final class Capture implements StatementInspector {
        private static final Map<String, Boolean> SQL = new ConcurrentHashMap<>();

        @Override
        public String inspect(String sql) {
            if (sql.contains("from posts ") && sql.contains("published_version") && sql.contains("clan_memberships")
                    && (sql.startsWith("select count(") || sql.contains("order by "))) {
                SQL.put(sql, true);
            }
            return sql;
        }
    }
}
