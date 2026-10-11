package com.company.project.module.event;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Opt-in preparation/upgrade check; refuses nonempty or nondedicated databases. */
class EventPostgresUpgradeVerification {
    private static final String OLD_COLUMNS = "id,created_at,updated_at,description,end_time,name,"
            + "start_time,clan_id,location_id,organizer_id,related_member_id";

    @Test
    void immutableV1CanBeExtendedWithoutLosingLegacyDataOrHistory() throws Exception {
        String url = System.getProperty("spring.datasource.url", System.getenv().getOrDefault("DB_URL", ""));
        assertThat(url).matches("jdbc:postgresql://(localhost|127\\.0\\.0\\.1):[0-9]+/genealogy_event01b_[a-z0-9_]+$");
        String user = System.getProperty("spring.datasource.username", System.getenv("DB_USER"));
        String password = System.getProperty("spring.datasource.password",
                System.getenv().getOrDefault("DB_PASS", ""));
        try (Connection connection = DriverManager.getConnection(url, user, password)) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
            assertThat(rows(connection, "select current_database() as db").get(0).get("db").toString())
                    .startsWith("genealogy_event01b_");
            assertThat(rows(connection, "select count(*) as n from information_schema.tables "
                    + "where table_schema='public'").get(0).get("n")).isEqualTo(0L);

            Flyway flyway = Flyway.configure().dataSource(url, user, password)
                    .locations("classpath:event/legacy-baseline").load();
            flyway.migrate();
            List<Map<String, Object>> history = rows(connection,
                    "select * from flyway_schema_history order by installed_rank");
            assertThat(history).hasSize(1);
            execute(connection, Files.readString(Path.of("src/test/resources/event/legacy-v1-fixture.sql")));
            List<Map<String, Object>> before = rows(connection, "select " + OLD_COLUMNS + " from events order by id");
            Map<String, List<Map<String, Object>>> dependents = dependents(connection);
            String script = Files.readString(Path.of("docs/event-schema/upgrade-event-metadata.sql"));
            execute(connection, script);

            assertThat(rows(connection, "select " + OLD_COLUMNS + " from events order by id")).isEqualTo(before);
            assertThat(dependents(connection)).isEqualTo(dependents);
            assertThat(rows(connection, "select * from flyway_schema_history order by installed_rank"))
                    .isEqualTo(history);
            assertThat(rows(connection, "select event_type,status,version from events"))
                    .hasSize(3).allSatisfy(row -> assertThat(row).containsEntry("event_type", "OTHER")
                            .containsEntry("status", "DRAFT").containsEntry("version", 0L));
            flyway.validate();
            assertConstraints(connection);

            SQLException repeated = assertThrows(SQLException.class, () -> execute(connection, script));
            assertThat(repeated.getSQLState()).isEqualTo("P0001");
            execute(connection, "ROLLBACK");
            assertThat(rows(connection, "select " + OLD_COLUMNS + " from events where id >= 9000001 order by id"))
                    .isEqualTo(before);
            assertThat(rows(connection, "select * from flyway_schema_history order by installed_rank"))
                    .isEqualTo(history);
            flyway.validate();
        }
    }

    void assertConstraints(Connection connection) throws SQLException {
        var named = rows(connection, "select conname from pg_constraint where conrelid='events'::regclass "
                + "and conname like 'ck_events_%'");
        assertThat(named).extracting(row -> row.get("conname")).containsExactlyInAnyOrder(
                "ck_events_type", "ck_events_status", "ck_events_version", "ck_events_published_time");
        var columns = rows(connection, "select column_name,is_nullable,data_type,character_maximum_length "
                + "from information_schema.columns where table_schema='public' and table_name='events' "
                + "and column_name in ('event_type','status','version')");
        assertThat(columns).hasSize(3).allSatisfy(row -> assertThat(row.get("is_nullable")).isEqualTo("NO"));

        LocalDateTime start = LocalDateTime.of(2026, 11, 15, 9, 0);
        invalid(connection, "INVALID", "DRAFT", 0L, start, null, "23514", "ck_events_type");
        invalid(connection, "OTHER", "INVALID", 0L, start, null, "23514", "ck_events_status");
        invalid(connection, "OTHER", "DRAFT", -1L, start, null, "23514", "ck_events_version");
        invalid(connection, null, "DRAFT", 0L, start, null, "23502", null);
        invalid(connection, "OTHER", null, 0L, start, null, "23502", null);
        invalid(connection, "OTHER", "DRAFT", null, start, null, "23502", null);
        invalid(connection, "OTHER", "PUBLISHED", 0L, null, null, "23514", "ck_events_published_time");
        invalid(connection, "OTHER", "CANCELLED", 0L, null, null, "23514", "ck_events_published_time");
        invalid(connection, "OTHER", "PUBLISHED", 0L, start, start, "23514", "ck_events_published_time");
        invalid(connection, "OTHER", "PUBLISHED", 0L, start, start.minusHours(1),
                "23514", "ck_events_published_time");
        insert(connection, "OTHER", "PUBLISHED", 0L, start, null);
        insert(connection, "MEMORIAL", "CANCELLED", 0L, start, start.plusHours(1));
        execute(connection, "insert into events(name,clan_id,created_at,updated_at) "
                + "values('SQL defaults fixture',9000001,now(),now())");
        assertThat(rows(connection, "select event_type,status,version from events where name='SQL defaults fixture'"))
                .singleElement().satisfies(row -> assertThat(row).containsEntry("event_type", "OTHER")
                        .containsEntry("status", "DRAFT").containsEntry("version", 0L));
    }

    private void invalid(Connection connection, String type, String status, Long version,
            LocalDateTime start, LocalDateTime end, String state, String constraint) {
        var error = assertThrows(PSQLException.class, () -> insert(connection, type, status, version, start, end));
        assertThat(error.getSQLState()).isEqualTo(state);
        if (constraint != null) {
            assertThat(error.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
        }
    }

    private void insert(Connection connection, String type, String status, Long version,
            LocalDateTime start, LocalDateTime end) throws SQLException {
        try (PreparedStatement query = connection.prepareStatement("insert into events "
                + "(name,clan_id,created_at,updated_at,event_type,status,version,start_time,end_time) "
                + "values('SQL constraint fixture',9000001,now(),now(),?,?,?,?,?)")) {
            query.setString(1, type);
            query.setString(2, status);
            query.setObject(3, version);
            query.setTimestamp(4, start == null ? null : Timestamp.valueOf(start));
            query.setTimestamp(5, end == null ? null : Timestamp.valueOf(end));
            query.executeUpdate();
        }
    }

    private Map<String, List<Map<String, Object>>> dependents(Connection connection) throws SQLException {
        var result = new LinkedHashMap<String, List<Map<String, Object>>>();
        for (String table : List.of("event_media", "notification_rules", "donations", "media_assets")) {
            result.put(table, rows(connection, "select * from " + table));
        }
        return result;
    }

    private void execute(Connection connection, String sql) throws SQLException {
        try (Statement query = connection.createStatement()) {
            query.execute(sql);
        }
    }

    private List<Map<String, Object>> rows(Connection connection, String sql) throws SQLException {
        var rows = new ArrayList<Map<String, Object>>();
        try (Statement query = connection.createStatement(); ResultSet values = query.executeQuery(sql)) {
            while (values.next()) {
                var row = new LinkedHashMap<String, Object>();
                for (int index = 1; index <= values.getMetaData().getColumnCount(); index++) {
                    row.put(values.getMetaData().getColumnLabel(index), values.getObject(index));
                }
                rows.add(row);
            }
        }
        return rows;
    }
}
