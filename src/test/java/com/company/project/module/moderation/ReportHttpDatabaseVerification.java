package com.company.project.module.moderation;

import com.company.project.module.donation.DonationBackupVerification;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.postgresql.util.PSQLException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.company.project.module.moderation.ReportHttpRuntime.require;

/** Uses the existing canonical full-database fingerprint, never a selected-row substitute. */
final class ReportHttpDatabaseVerification {
    private final DataSource source;
    private final Path output;
    private Object fingerprint;
    private long reports;
    private long histories;
    private long actors;
    private long tables;
    private long sequences;

    ReportHttpDatabaseVerification(DataSource source, Path output) {
        this.source = source;
        this.output = output;
    }

    void capture() throws Exception {
        JdbcTemplate jdbc = new JdbcTemplate(source);
        reports = jdbc.queryForObject("select count(*) from reports", Long.class);
        histories = jdbc.queryForObject("select count(*) from report_histories where context_sealed", Long.class);
        actors = jdbc.queryForObject("select count(*) from report_context_actors", Long.class);
        require(reports >= 10 && histories > reports && actors > histories, "Retained Report fixture incomplete");
        tables = jdbc.queryForObject("select count(*) from pg_tables where schemaname='public'", Long.class);
        sequences = jdbc.queryForObject("select count(*) from pg_sequences where schemaname='public'", Long.class);
        require(tables == 72 && sequences == 63, "Full schema census mismatch");
        require(jdbc.queryForObject("select count(*) from pg_constraint where connamespace='public'::regnamespace and not convalidated", Long.class) == 0,
                "Unvalidated database constraints");
        fingerprint = DonationBackupVerification.databaseFingerprint(source);
        System.out.println("REPORT BACKUP capture: retained reports=" + reports + " histories=" + histories + " actors=" + actors + "; all rows/sequences/schema");
    }

    String restore(String url) throws Exception {
        ReportHttpRuntime.Target target = ReportHttpRuntime.beforeSpring(url);
        require(url.endsWith("_report_http"), "Only original Report DB may be backed up");
        String database = url.substring(url.lastIndexOf('/') + 1);
        String restored = database.replace("_report_http", "_report_restore");
        Path archive = output.resolve("synthetic-report-http.dump");
        List<String> server = List.of("--no-password", "-h", "127.0.0.1", "-p", "15442", "-U", target.user());
        pg("createdb", concat(server, List.of(restored)));
        pg("pg_dump", concat(server, List.of("-d", database, "-Fc", "-f", archive.toString())));
        require(Files.size(archive) > 0, "Empty Report archive");
        pg("pg_restore", List.of("--list", archive.toString()));
        pg("pg_restore", concat(server, List.of("-d", restored, "--single-transaction", "--exit-on-error", archive.toString())));
        System.out.println("REPORT BACKUP archive readable; bytes=" + Files.size(archive) + "; restored into NEW owned database");
        return url.substring(0, url.lastIndexOf('/') + 1) + restored;
    }

    void assertUnchanged(DataSource restored) throws Exception {
        require(fingerprint.equals(DonationBackupVerification.databaseFingerprint(restored)), "Full restored row/sequence/schema fingerprint changed");
        System.out.println("REPORT RESTORE full row/sequence/schema fingerprint PASS");
    }

    void constraints(DataSource restored) throws Exception {
        try (Connection c = restored.getConnection()) {
            reject(c, "retained-report", "delete from reports", "23514", "tr_report_immutable_identity");
            reject(c, "sealed-history", "delete from report_histories", "23514", "tr_report_history_immutable");
            reject(c, "context-actors", "delete from report_context_actors", "23514", "tr_report_actor_immutable");
            reject(c, "referenced-audit", "delete from audit_logs where id in (select audit_id from report_histories)", "23514", "tr_report_audit_immutable");
            List<String> columns = new JdbcTemplate(restored).queryForList(
                    "select column_name from information_schema.columns where table_schema='public' and table_name='reports' order by ordinal_position", String.class);
            List<String> original = columns.stream().map(column -> column.equals("id") ? "-9300000" : quote(column)).toList();
            Long unusedMember = new JdbcTemplate(restored).queryForObject("select m.id from family_members m where m.family_tree_id="
                    + "(select tree_id from reports where status='PENDING' and live_member_id is not null order by id limit 1) "
                    + "and not exists(select 1 from reports r where r.target_type='FAMILY_MEMBER' and r.target_id=m.id) order by m.id limit 1", Long.class);
            require(unusedMember != null, "Independent request-unique fixture missing");
            List<String> requestOnly = new ArrayList<>(original);
            requestOnly.set(columns.indexOf("target_id"), unusedMember.toString());
            requestOnly.set(columns.indexOf("live_member_id"), unusedMember.toString());
            requestOnly.set(columns.indexOf("open_target_id"), unusedMember.toString());
            reject(c, "request-unique", cloneReport(columns, requestOnly), "23505", "uk_report_request");
            List<String> requestChanged = new ArrayList<>(original);
            requestChanged.set(columns.indexOf("request_id"), "'11111111-1111-4111-8111-111111111111'::uuid");
            reject(c, "open-case-unique", cloneReport(columns, requestChanged), "23505", "uk_report_open");
        }
        assertUnchanged(restored);
        Map<String, Object> result = Map.of("retainedReports", reports, "sealedHistories", histories, "contextActors", actors,
                "tablesFingerprinted", tables, "sequencesFingerprinted", sequences, "nativeConstraintProbes", 6, "failures", 0,
                "syntheticProvenanceAndActionOnly", true);
        Files.writeString(output.resolve("report-backup-summary.json"), new ObjectMapper().writeValueAsString(result), StandardCharsets.UTF_8);
    }

    private String cloneReport(List<String> columns, List<String> values) {
        return "insert into public.reports (" + String.join(",", columns.stream().map(ReportHttpDatabaseVerification::quote).toList())
                + ") select " + String.join(",", values) + " from public.reports where status='PENDING' and live_member_id is not null order by id limit 1";
    }

    private void reject(Connection c, String label, String sql, String state, String constraint) throws Exception {
        c.setAutoCommit(false);
        try {
            try (var statement = c.createStatement()) {
                statement.execute(sql);
                statement.execute("set constraints all immediate");
            }
            throw new AssertionError("Expected named database constraint rejection");
        } catch (PSQLException error) {
            if (error.getServerErrorMessage() != null) {
                String actual = error.getServerErrorMessage().getConstraint();
                if (actual != null && actual.matches("[a-z_]{1,80}") && error.getSQLState().matches("[A-Z0-9]{5}")) {
                    System.out.println("REPORT SQL observation " + label + " | SQLSTATE=" + error.getSQLState() + " constraint=" + actual);
                }
            }
            require(state.equals(error.getSQLState()) && error.getServerErrorMessage() != null
                    && constraint.equals(error.getServerErrorMessage().getConstraint()), "Unexpected native constraint");
            System.out.println("REPORT RESTORE SQL " + label + " | SQLSTATE=" + state + " constraint=" + constraint + " | PASS");
        } finally {
            c.rollback();
            c.setAutoCommit(true);
        }
    }

    private void pg(String tool, List<String> arguments) throws Exception {
        Path executable = Path.of(System.getenv("DONATION01F_PG_BIN")).resolve(tool + ".exe").toRealPath();
        List<String> command = new ArrayList<>();
        command.add(executable.toString());
        command.addAll(arguments);
        Process process = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(output.resolve("report-" + tool + "-private.log").toFile()).start();
        try {
            require(process.waitFor(90, TimeUnit.SECONDS) && process.exitValue() == 0, "Owned PostgreSQL tool failed");
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                require(process.waitFor(10, TimeUnit.SECONDS), "Owned PostgreSQL helper failed to stop");
            }
        }
    }

    private static List<String> concat(List<String> left, List<String> right) {
        List<String> result = new ArrayList<>(left);
        result.addAll(right);
        return result;
    }

    private static String quote(String name) {
        require(name.matches("[a-z_]+"), "Unsafe metadata identifier");
        return '"' + name + '"';
    }
}
