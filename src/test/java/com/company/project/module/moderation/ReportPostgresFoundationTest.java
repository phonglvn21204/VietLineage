package com.company.project.module.moderation;

import com.company.project.common.config.FreshPostgresMigrationStrategy;
import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import com.company.project.module.donation.DonationBackupVerification;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.support.ReportConstraintViolation;
import org.flywaydb.core.Flyway;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.support.TransactionTemplate;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/** Direct SQL fake fixtures exercise DB integrity, not HTTP authentication or provenance certification. */
@Tag("postgres-concurrency")
class ReportPostgresFoundationTest {
    private static final OffsetDateTime TIME = Instant.parse("2026-10-15T00:00:00Z").atOffset(ZoneOffset.UTC);
    private DataSource server;
    private DataSource source;
    private String prefix;
    private Path output;
    private boolean fresh;

    @BeforeEach
    void dedicatedNativeClusterOnly() throws Exception {
        String url = System.getenv("DB_URL");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(focused|full|fresh_full)");
        assertThat(System.getenv("DB_USER")).isEqualTo("vl_donation01f");
        output = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
        assertThat(output.startsWith(Path.of(System.getenv("TEMP")).toRealPath())).isTrue();
        assertThat(output.getFileName().toString()).startsWith("vietlineage-donation01f-");
        server = new DriverManagerDataSource(url, "vl_donation01f", "");
        try (Connection c = server.getConnection(); var s = c.createStatement(); var rows = s.executeQuery("show data_directory")) {
            assertThat(c.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
            assertThat(rows.next()).isTrue();
            assertThat(Path.of(rows.getString(1)).toRealPath()).isEqualTo(output.resolve("pgdata").toRealPath());
        }
        prefix = url.substring(0, url.lastIndexOf('/') + 1);
        fresh = "true".equals(System.getenv("DB_BASELINE_VERIFY"));
        source = database();
        migrate(source, fresh, true);
        fixture(new JdbcTemplate(source));
    }

    @ParameterizedTest
    @EnumSource(ReportTargetType.class)
    void fourTargetsCommitWithSealedHistoryAndActualNamedConstraints(ReportTargetType type) {
        long id = transaction(j -> create(j, type, UUID.randomUUID(), 2, false, false, Map.of()));
        JdbcTemplate jdbc = new JdbcTemplate(source);
        assertThat(jdbc.queryForObject("select target_type from reports where id=?", String.class, id)).isEqualTo(type.name());
        assertThat(jdbc.queryForObject("select count(*) from report_histories where report_id=? and context_sealed", Long.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from pg_constraint where connamespace='public'::regnamespace and not convalidated", Long.class)).isZero();
        assertThat(jdbc.queryForObject("select count(*) from pg_constraint where conname in ('uk_report_open','uk_report_request',"
                + "'fk_report_live_website','fk_report_live_post','fk_report_live_tree','fk_report_live_member','fk_report_live_relationship')", Long.class)).isEqualTo(7);
        assertThat(jdbc.queryForObject("select count(*) from pg_trigger where tgname in ('ct_report_lifecycle_history',"
                + "'ct_report_history_lifecycle','ct_report_actor_lifecycle') and tgdeferrable and tginitdeferred", Long.class)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from pg_constraint where conrelid in ('reports'::regclass,"
                + "'report_histories'::regclass,'report_context_actors'::regclass) and contype='f' and confdeltype='c'", Long.class)).isZero();
    }

    @ParameterizedTest
    @EnumSource(ReportTargetType.class)
    void crossScopeReferencesAreRejectedByDatabaseWithoutJavaPrecheck(ReportTargetType type) {
        Map<String, Object> wrong = new LinkedHashMap<>();
        wrong.put("clan_id", 2L);
        wrong.put("live_clan_id", 2L);
        String constraint;
        if (type == ReportTargetType.CLAN_WEBSITE) {
            constraint = "fk_report_live_website";
        } else if (type == ReportTargetType.POST) {
            wrong.put("website_scope_id", 102L);
            wrong.put("live_website_id", 102L);
            constraint = "fk_report_live_post";
        } else {
            wrong.put("tree_id", 22L);
            wrong.put("live_tree_id", 22L);
            constraint = type == ReportTargetType.FAMILY_MEMBER ? "fk_report_live_member" : "fk_report_live_relationship";
        }
        rejected(() -> transaction(j -> create(j, type, UUID.randomUUID(), 2, false, false, wrong)), "23503", constraint);
        assertEmptyCommands();
    }

    @ParameterizedTest
    @ValueSource(strings = {"live_clan_id", "live_tree_id", "live_member_id", "request_id", "open_target_type", "open_target_id", "concerns_owner"})
    void nullDoesNotBypassInitialTargetAndMandatoryFields(String field) {
        Map<String, Object> invalid = new LinkedHashMap<>();
        invalid.put(field, null);
        PSQLException error = nativeError(catchThrowable(() -> transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER,
                UUID.randomUUID(), 2, false, false, invalid))));
        assertThat(error.getSQLState()).isEqualTo("23514");
        assertEmptyCommands();
    }

    @ParameterizedTest
    @ValueSource(strings = {"reporter_id", "target_id", "tree_id", "request_id", "request_fingerprint", "record_origin"})
    void canonicalIdentityAndRequestBindingCannotChange(String field) {
        long id = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        String value = switch (field) {
            case "request_id" -> "'" + UUID.randomUUID() + "'";
            case "request_fingerprint" -> "repeat('b',64)";
            case "record_origin" -> "'LEGACY_UNTRUSTED'";
            default -> "999999";
        };
        rejected(() -> new JdbcTemplate(source).update("update reports set " + field + "=" + value + " where id=?", id),
                "23514", "tr_report_immutable_identity");
        assertThat(new JdbcTemplate(source).queryForObject("select version from reports where id=?", Long.class, id)).isZero();
    }

    @Test
    void hardDeleteDetachesLiveTupleWithoutLosingReceiptHistoryOrCanonicalIdentity() {
        long id = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        JdbcTemplate jdbc = new JdbcTemplate(source);
        jdbc.update("delete from family_members where id=113");
        assertThat(jdbc.queryForMap("select live_tree_id,live_member_id from reports where id=?", id).values()).containsOnlyNulls();
        assertThat(jdbc.queryForObject("select target_id from reports where id=?", Long.class, id)).isEqualTo(113);
        assertThat(jdbc.queryForObject("select tree_id from reports where id=?", Long.class, id)).isEqualTo(11);
        assertThat(jdbc.queryForObject("select count(*) from report_histories where report_id=?", Long.class, id)).isEqualTo(1);
        assertThat(jdbc.queryForObject("select count(*) from report_context_actors", Long.class)).isEqualTo(1);
        rejected(() -> jdbc.update("update reports set live_tree_id=11,live_member_id=113 where id=?", id), "23514", "tr_report_immutable_identity");
        rejected(() -> transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of())),
                "23505", "uk_report_open");
    }

    @Test
    void unknownProvenanceAndOwnerConflictCannotBeReplacedByEmptyActorSets() {
        long unknown = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        rejected(() -> transaction(j -> { start(j, unknown); return null; }), "23514", "ct_report_lifecycle_history");
        long conflict = transaction(j -> create(j, ReportTargetType.POST, UUID.randomUUID(), 2, true, true, Map.of()));
        rejected(() -> transaction(j -> { start(j, conflict); return null; }), "23514", "ct_report_lifecycle_history");
        assertThat(new JdbcTemplate(source).queryForObject("select count(*) from reports where status='PENDING' and version=0", Long.class)).isEqualTo(2);
    }

    @Test
    void terminalCommandReleasesOpenKeyAtomicallyButDoesNotDeleteExistingHistory() {
        long id = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, true, false, Map.of()));
        transaction(j -> { start(j, id); return null; });
        transaction(j -> { reject(j, id); return null; });
        JdbcTemplate jdbc = new JdbcTemplate(source);
        assertThat(jdbc.queryForMap("select open_target_type,open_target_id from reports where id=?", id).values()).containsOnlyNulls();
        assertThat(jdbc.queryForObject("select version from reports where id=?", Long.class, id)).isEqualTo(2);
        assertThat(jdbc.queryForObject("select count(*) from report_histories where report_id=?", Long.class, id)).isEqualTo(3);
        transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        rejected(() -> jdbc.update("delete from reports where id=?", id), "23514", "tr_report_immutable_identity");
        rejected(() -> jdbc.update("update reports set status='PENDING',version=version+1 where id=?", id), "23514", "tr_report_immutable_identity");
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing-history", "unsealed", "missing-audit", "missing-reporter", "bad-audit", "bad-history"})
    void incompleteCommandRollsBackReportHistoryActorsAndAudit(String fault) {
        Throwable failure = catchThrowable(() -> transaction(j -> {
            long id = insert(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, Map.of());
            if ("missing-history".equals(fault)) { return id; }
            long h = history(j, id, "SUBMITTED", 0, 2, TIME, null, "PENDING", false, false, false);
            if (!"missing-reporter".equals(fault)) { actor(j, h, 2, "REPORTER"); }
            if (!"unsealed".equals(fault)) { seal(j, h); }
            if ("missing-audit".equals(fault)) { j.update("update report_histories set audit_id=999999 where id=?", h); }
            if ("bad-audit".equals(fault)) { j.update("update audit_logs set details='Synthetic forbidden text' where entity_id=?", id); }
            if ("bad-history".equals(fault)) { j.update("update report_histories set observed_target_version=999 where id=?", h); }
            return id;
        }));
        assertThat(nativeError(failure).getSQLState()).isEqualTo("23514");
        assertEmptyCommands();
    }

    @Test
    void actorsAndSealedContextsCannotBeExtendedEditedOrDeleted() {
        long id = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        JdbcTemplate j = new JdbcTemplate(source);
        long h = j.queryForObject("select id from report_histories where report_id=?", Long.class, id);
        rejected(() -> actor(j, h, 5, "CREATOR"), "23514", "tr_report_actor_capacity");
        rejected(() -> j.update("update report_context_actors set actor_kind='EDITOR' where history_id=?", h), "23514", "tr_report_actor_immutable");
        rejected(() -> j.update("delete from report_context_actors where history_id=?", h), "23514", "tr_report_actor_immutable");
        rejected(() -> j.update("update report_histories set context_sealed=false where id=?", h), "23514", "tr_report_history_immutable");
        rejected(() -> j.update("delete from report_histories where id=?", h), "23514", "tr_report_history_immutable");
    }

    @Test
    void contextCapacityIsEnforcedByDbUnderParentRowLock() {
        rejected(() -> transaction(j -> {
            long id = insert(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, Map.of());
            long h = history(j, id, "SUBMITTED", 0, 2, TIME, null, "PENDING", false, false, false);
            for (int actor = 1; actor <= 257; actor++) { actor(j, h, actor, "CREATOR"); }
            seal(j, h);
            return id;
        }), "23514", "tr_report_actor_capacity");
        assertEmptyCommands();
    }

    @Test
    void legacyRowsAndTimestampsArePreservedOnBothIncrementalLineages() {
        for (boolean lineage : new boolean[]{false, true}) {
            DataSource legacy = database();
            migrate(legacy, lineage, false);
            JdbcTemplate j = new JdbcTemplate(legacy);
            fixture(j);
            j.update("insert into reports(created_at,updated_at,reporter_id,target_type,target_id,reason,description,status) "
                    + "values('2001-01-01 12:34:56','2002-02-02 01:02:03',2,'UNKNOWN_LEGACY',999999,'Legacy reason','Synthetic retained text',null)");
            Object old = j.queryForList("select id,created_at,updated_at,reporter_id,target_type,target_id,reason,description,status from reports");
            migrate(legacy, lineage, true);
            assertThat(j.queryForList("select id,created_at,updated_at,reporter_id,target_type,target_id,reason,description,status from reports")).isEqualTo(old);
            assertThat(j.queryForObject("select record_origin from reports", String.class)).isEqualTo("LEGACY_UNTRUSTED");
            assertThat(j.queryForObject("select count(*) from report_histories", Long.class)).isZero();
            rejected(() -> j.update("update reports set record_origin='MVP'"), "23514", "tr_report_immutable_identity");
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void concurrentPhysicalConnectionsHaveExactlyOneUniqueWinner(boolean sameRequest) throws Exception {
        UUID shared = UUID.randomUUID();
        CyclicBarrier barrier = new CyclicBarrier(2);
        var pool = Executors.newFixedThreadPool(2);
        try {
            var a = pool.submit(() -> raceCreate(ReportTargetType.FAMILY_MEMBER, shared, barrier));
            var b = pool.submit(() -> raceCreate(sameRequest ? ReportTargetType.POST : ReportTargetType.FAMILY_MEMBER,
                    sameRequest ? shared : UUID.randomUUID(), barrier));
            List<Race> results = List.of(a.get(20, TimeUnit.SECONDS), b.get(20, TimeUnit.SECONDS));
            assertThat(results).extracting(Race::pid).doesNotHaveDuplicates();
            assertThat(results).extracting(Race::result).containsExactlyInAnyOrder("COMMITTED", sameRequest ? "uk_report_request" : "uk_report_open");
            JdbcTemplate j = new JdbcTemplate(source);
            assertThat(j.queryForObject("select count(*) from reports", Long.class)).isEqualTo(1);
            assertThat(j.queryForObject("select count(*) from report_histories", Long.class)).isEqualTo(1);
            assertThat(j.queryForObject("select count(*) from audit_logs", Long.class)).isEqualTo(1);
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void attachDeleteRaceObservesActualBlockingAndBothCommitOrders(boolean insertFirst) throws Exception {
        var pool = Executors.newSingleThreadExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        try (Connection first = source.getConnection(); Connection second = source.getConnection()) {
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            JdbcTemplate a = new JdbcTemplate(new SingleConnectionDataSource(first, true));
            JdbcTemplate b = new JdbcTemplate(new SingleConnectionDataSource(second, true));
            int firstPid = a.queryForObject("select pg_backend_pid()", Integer.class);
            int secondPid = b.queryForObject("select pg_backend_pid()", Integer.class);
            assertThat(firstPid).isNotEqualTo(secondPid);
            if (insertFirst) { create(a, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()); }
            else { a.update("delete from family_members where id=113"); }
            var loser = pool.submit(() -> {
                entered.countDown();
                try {
                    if (insertFirst) { b.update("delete from family_members where id=113"); }
                    else { create(b, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()); }
                    second.commit();
                    return "COMMITTED";
                } catch (Exception error) {
                    second.rollback();
                    PSQLException sql = nativeError(error);
                    assertThat(sql.getSQLState()).isEqualTo("23503");
                    return sql.getServerErrorMessage().getConstraint();
                }
            });
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(10);
            boolean blocked = false;
            while (!blocked && System.nanoTime() < deadline) {
                blocked = Boolean.TRUE.equals(new JdbcTemplate(source).queryForObject("select ?=any(pg_blocking_pids(?))", Boolean.class, firstPid, secondPid));
            }
            assertThat(blocked).as("native competing PID is blocked by the first transaction").isTrue();
            first.commit();
            assertThat(loser.get(20, TimeUnit.SECONDS)).isEqualTo(insertFirst ? "COMMITTED" : "fk_report_live_member");
            JdbcTemplate j = new JdbcTemplate(source);
            assertThat(j.queryForObject("select count(*) from family_members where id=113", Long.class)).isZero();
            assertThat(j.queryForObject("select count(*) from reports", Long.class)).isEqualTo(insertFirst ? 1 : 0);
            assertThat(j.queryForObject("select count(*) from report_histories", Long.class)).isEqualTo(insertFirst ? 1 : 0);
            assertThat(j.queryForObject("select count(*) from reports where live_member_id is not null", Long.class)).isZero();
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    void retainedTombstoneAndHistoryRestoreIntoNewDbWithoutDeletingEvidence() throws Exception {
        long id = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        transaction(j -> {
            j.update("update reports set version=1,description=null,description_scrubbed_at=?,changed_at=? where id=?", TIME.plusSeconds(3), TIME.plusSeconds(3), id);
            long h = history(j, id, "CONTENT_SCRUBBED", 1, 3, TIME.plusSeconds(3), "PENDING", "PENDING", false, false, true);
            seal(j, h);
            return null;
        });
        new JdbcTemplate(source).update("delete from family_members where id=113");
        Object before = DonationBackupVerification.databaseFingerprint(source);
        Path dump = output.resolve("report01b-" + UUID.randomUUID() + ".dump");
        String database = databaseName(source);
        pg("pg_dump", "--no-password", "-h", "127.0.0.1", "-p", "15442", "-U", "vl_donation01f", "-Fc", "-f", dump.toString(), database);
        DataSource restored = database();
        pg("pg_restore", "--no-password", "--exit-on-error", "--no-owner", "--no-privileges", "-h", "127.0.0.1", "-p", "15442", "-U", "vl_donation01f", "-d", databaseName(restored), dump.toString());
        assertThat(DonationBackupVerification.databaseFingerprint(restored)).isEqualTo(before);
        JdbcTemplate j = new JdbcTemplate(restored);
        assertThat(j.queryForObject("select live_member_id from reports where id=?", Long.class, id)).isNull();
        assertThat(j.queryForObject("select description from reports where id=?", String.class, id)).isNull();
        assertThat(j.queryForObject("select version from reports where id=?", Long.class, id)).isEqualTo(1);
        assertThat(j.queryForObject("select count(*) from report_histories where report_id=?", Long.class, id)).isEqualTo(2);
        rejected(() -> j.update("delete from report_histories where report_id=?", id), "23514", "tr_report_history_immutable");
        assertThat(DonationBackupVerification.databaseFingerprint(restored)).isEqualTo(before);
    }

    private Race raceCreate(ReportTargetType type, UUID request, CyclicBarrier barrier) throws Exception {
        try (Connection c = source.getConnection()) {
            c.setAutoCommit(false);
            JdbcTemplate j = new JdbcTemplate(new SingleConnectionDataSource(c, true));
            int pid = j.queryForObject("select pg_backend_pid()", Integer.class);
            barrier.await(10, TimeUnit.SECONDS);
            try {
                create(j, type, request, 2, false, false, Map.of());
                c.commit();
                return new Race(pid, "COMMITTED");
            } catch (Exception error) {
                c.rollback();
                PSQLException sql = nativeError(error);
                assertThat(sql.getSQLState()).isEqualTo("23505");
                return new Race(pid, sql.getServerErrorMessage().getConstraint());
            }
        }
    }

    @Test
    void reportMigrationFailureRollsBackEveryNewTableConstraintAndColumnOnBothLineages() throws Exception {
        for (boolean lineage : new boolean[]{false, true}) {
            DataSource target = database();
            migrate(target, lineage, false);
            JdbcTemplate j = new JdbcTemplate(target);
            fixture(j);
            j.execute("create index idx_report_owner_queue on users(id)");
            Object before = DonationBackupVerification.databaseFingerprint(target);
            assertThatThrownBy(() -> migrate(target, lineage, true)).isInstanceOf(RuntimeException.class);
            assertThat(DonationBackupVerification.databaseFingerprint(target)).isEqualTo(before);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"failed-v5", "unknown-v5", "extra-v6", "checksum-v5", "old-target"})
    void reportFreshHistoryAndTargetCannotBroadenTheGuardOrRepairChecksum(String fault) throws Exception {
        DataSource target = database();
        migrate(target, true, true);
        JdbcTemplate j = new JdbcTemplate(target);
        switch (fault) {
            case "failed-v5" -> j.update("update flyway_schema_history set success=false where version='5'");
            case "unknown-v5" -> j.update("update flyway_schema_history set script='UNKNOWN.sql' where version='5'");
            case "extra-v6" -> j.update("insert into flyway_schema_history(installed_rank,version,description,type,script,installed_by,execution_time,success) "
                    + "values(6,'6','Synthetic','SQL','UNKNOWN.sql','synthetic',0,true)");
            case "checksum-v5" -> j.update("update flyway_schema_history set checksum=checksum+1 where version='5'");
            case "old-target" -> { }
            default -> throw new AssertionError("Unknown guard fixture");
        }
        Object before = DonationBackupVerification.databaseFingerprint(target);
        Flyway flyway = Flyway.configure().dataSource(target).locations(FreshPostgresMigrationStrategy.LOCATION,
                FreshPostgresUpgradeStrategy.UPGRADE_LOCATION).schemas("public").defaultSchema("public")
                .target(fault.equals("old-target") ? "5" : FreshPostgresUpgradeStrategy.TARGET).cleanDisabled(true).baselineOnMigrate(false).validateOnMigrate(true).load();
        MockEnvironment env = new MockEnvironment(); env.setActiveProfiles("postgres", "postgres-fresh-upgrade");
        assertThatThrownBy(() -> new FreshPostgresUpgradeStrategy(env).migrate(flyway)).isInstanceOf(RuntimeException.class);
        assertThat(DonationBackupVerification.databaseFingerprint(target)).isEqualTo(before);
    }

    @Test
    void onlyReportReferencedAuditIsProtectedFromMutation() {
        long id = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        JdbcTemplate j = new JdbcTemplate(source);
        rejected(() -> j.update("update audit_logs set details='Synthetic forbidden mutation' where entity_type='REPORT' and entity_id=?", id),
                "23514", "tr_report_audit_immutable");
        rejected(() -> j.update("delete from audit_logs where entity_type='REPORT' and entity_id=?", id), "23514", "tr_report_audit_immutable");
        long unrelated = j.queryForObject("insert into audit_logs(created_at,updated_at,actor_id,action,entity_type,entity_id) "
                + "values(now(),now(),3,'SYNTHETIC','OTHER',1) returning id", Long.class);
        assertThat(j.update("update audit_logs set details='Synthetic unrelated' where id=?", unrelated)).isEqualTo(1);
        assertThat(j.update("delete from audit_logs where id=?", unrelated)).isEqualTo(1);
    }

    long create(JdbcTemplate j, ReportTargetType type, UUID request, long reporter, boolean known, boolean concerns, Map<String, Object> overrides) {
        Map<String, Object> values = new LinkedHashMap<>(overrides);
        if (!values.containsKey("concerns_owner")) { values.put("concerns_owner", concerns); }
        long id = insert(j, type, request, reporter, values);
        long h = history(j, id, "SUBMITTED", 0, reporter, TIME, null, "PENDING", known, false, false);
        actor(j, h, reporter, "REPORTER");
        if (concerns) { actor(j, h, 3, "CONCERNED_OWNER"); }
        seal(j, h);
        if (Boolean.TRUE.equals(j.queryForObject("select to_regclass('public.report_quota_charges') is not null", Boolean.class))) {
            j.update("insert into report_quota_charges(report_id,actor_id,clan_id,admitted_at) "
                    + "select ?,?,1,last_observed_at from report_quota_states where id=1", id, reporter);
        }
        return id;
    }

    @Test
    void quotaUpgradePreservesExistingReportsWithoutInventingChargesAndSeedsClosed() {
        long old = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        upgradeQuota();
        JdbcTemplate j = new JdbcTemplate(source);
        assertThat(j.queryForObject("select count(*) from report_quota_charges", Long.class)).isZero();
        assertThat(j.queryForObject("select count(*) from reports where id=?", Long.class, old)).isEqualTo(1);
        assertThat(j.queryForObject("select mode from report_quota_states where id=1", String.class)).isEqualTo("CLOSED");
        assertThat(j.queryForObject("select coverage_started_at is null from report_quota_states where id=1", Boolean.class)).isTrue();
        long added = transaction(q -> create(q, ReportTargetType.POST, UUID.randomUUID(), 2, false, false, Map.of()));
        assertThat(j.queryForObject("select count(*) from report_quota_charges where report_id=?", Long.class, added)).isEqualTo(1);
        assertThat(j.queryForObject("select count(*) from pg_constraint where conrelid in ('report_quota_states'::regclass,"
                + "'report_quota_buckets'::regclass,'report_quota_charges'::regclass,'report_quota_permits'::regclass) and not convalidated", Long.class)).isZero();
        assertThat(j.queryForObject("select count(*) from pg_constraint where conname in ('pk_report_quota_state','pk_report_quota_bucket',"
                + "'pk_report_quota_charge','pk_report_quota_permit','fk_report_quota_charge_report','fk_report_quota_charge_store',"
                + "'fk_report_quota_bucket_store','fk_report_quota_permit_store')", Long.class)).isEqualTo(8);
        assertThat(j.queryForObject("select count(*) from pg_indexes where schemaname='public' and indexname like 'idx_report_quota_%'", Long.class)).isEqualTo(7);
        assertThat(j.queryForObject("select count(*) from pg_trigger where tgname in ('ct_report_quota_charge_scope',"
                + "'ct_report_quota_charge_required') and tgdeferrable and tginitdeferred", Long.class)).isEqualTo(2);
        assertThat(j.queryForObject("select count(*) from pg_constraint where conrelid in ('report_quota_charges'::regclass,"
                + "'report_quota_permits'::regclass,'report_quota_buckets'::regclass) and contype='f' and confdeltype='c'", Long.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void quotaMissingOrMismatchedChargeRollsBackTheWholeCommand(boolean mismatch) {
        upgradeQuota();
        rejected(() -> transaction(j -> {
            long id = insert(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, Map.of());
            long h = history(j, id, "SUBMITTED", 0, 2, TIME, null, "PENDING", false, false, false);
            actor(j, h, 2, "REPORTER");
            seal(j, h);
            if (mismatch) {
                j.update("insert into report_quota_charges(report_id,actor_id,clan_id,admitted_at) "
                        + "select ?,3,1,last_observed_at from report_quota_states where id=1", id);
            }
            return id;
        }), "23514", mismatch ? "ct_report_quota_charge_scope" : "ct_report_quota_charge_required");
        assertEmptyCommands();
        assertThat(new JdbcTemplate(source).queryForObject("select count(*) from report_quota_charges", Long.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"state-reset", "state-delete", "state-clock", "state-profile", "bucket-subject", "bucket-credit", "bucket-clock", "permit-route", "permit-subject", "truncate"})
    void quotaDirectSqlCannotBypassNamedShapeAndScopeGuards(String fault) {
        upgradeQuota();
        JdbcTemplate j = new JdbcTemplate(source);
        String sql = switch (fault) {
            case "state-reset" -> "update report_quota_states set scope_epoch=gen_random_uuid()";
            case "state-delete" -> "delete from report_quota_states";
            case "state-clock" -> "update report_quota_states set last_observed_at=initialized_at-interval '1 second'";
            case "state-profile" -> "update report_quota_states set profile_id='synthetic'";
            case "bucket-subject" -> "insert into report_quota_buckets values('GLOBAL',1,1,0,now(),now())";
            case "bucket-credit" -> "insert into report_quota_buckets values('USER_READ',2,1,600000001,now(),now())";
            case "bucket-clock" -> "insert into report_quota_buckets values('USER_READ',2,1,0,now(),now()-interval '1 second')";
            case "permit-route" -> "insert into report_quota_permits values(gen_random_uuid(),gen_random_uuid(),1,null,now(),'UNKNOWN')";
            case "permit-subject" -> "insert into report_quota_permits values(gen_random_uuid(),gen_random_uuid(),1,0,now(),'READ')";
            case "truncate" -> "truncate report_quota_buckets";
            default -> throw new AssertionError("Unknown quota fixture");
        };
        String constraint = switch (fault) {
            case "state-reset", "state-delete", "state-clock" -> "tr_report_quota_state_identity";
            case "state-profile" -> "ck_report_quota_state_profile";
            case "bucket-subject" -> "ck_report_quota_bucket_subject";
            case "bucket-credit" -> "ck_report_quota_bucket_credit";
            case "bucket-clock" -> "ck_report_quota_bucket_clock";
            case "permit-route" -> "ck_report_quota_permit_route";
            case "permit-subject" -> "ck_report_quota_permit_subject";
            default -> "tr_report_quota_retained";
        };
        rejected(() -> j.execute(sql), "23514", constraint);
    }

    @Test
    void quotaChargeIsImmutableAndCannotBeDeletedWhileBudgetIsLive() {
        upgradeQuota();
        long id = transaction(j -> create(j, ReportTargetType.FAMILY_MEMBER, UUID.randomUUID(), 2, false, false, Map.of()));
        JdbcTemplate j = new JdbcTemplate(source);
        rejected(() -> j.update("update report_quota_charges set actor_id=3 where report_id=?", id), "23514", "tr_report_quota_charge_immutable");
        rejected(() -> j.update("delete from report_quota_charges where report_id=?", id), "23514", "tr_report_quota_charge_live");
        rejected(() -> j.update("insert into report_quota_charges select * from report_quota_charges where report_id=?", id), "23505", "pk_report_quota_charge");
        assertThat(j.queryForObject("select count(*) from report_quota_charges", Long.class)).isEqualTo(1);
    }

    @Test
    void quotaBucketCapacityIsBoundedAndMultirowFailureIsAtomicWithoutLiveEviction() {
        upgradeQuota();
        JdbcTemplate j = new JdbcTemplate(source);
        j.execute("insert into report_quota_buckets select 'USER_READ',i,1,0,now(),now() from generate_series(1,20000) i");
        rejected(() -> j.execute("insert into report_quota_buckets values('USER_WRITE',20001,1,0,now(),now())"), "23514", "ct_report_quota_capacity");
        rejected(() -> j.execute("delete from report_quota_buckets where subject_id=1"), "23514", "tr_report_quota_bucket_live");
        assertThat(j.queryForObject("select count(*) from report_quota_buckets", Long.class)).isEqualTo(20000);
        assertThat(j.queryForObject("select sum(credit_units) from report_quota_buckets", Long.class)).isZero();
    }

    @Test
    void quotaPermitsBindOnceAndHaveNoAgeBasedAutomaticRelease() {
        upgradeQuota();
        JdbcTemplate j = new JdbcTemplate(source);
        UUID permit = UUID.randomUUID();
        j.update("insert into report_quota_permits values(?,gen_random_uuid(),1,null,clock_timestamp()-interval '49 hours','READ')", permit);
        assertThat(j.update("update report_quota_permits set actor_id=2 where permit_id=?", permit)).isEqualTo(1);
        rejected(() -> j.update("update report_quota_permits set actor_id=3 where permit_id=?", permit), "23514", "tr_report_quota_permit_identity");
        rejected(() -> j.update("update report_quota_permits set actor_id=null where permit_id=?", permit), "23514", "tr_report_quota_permit_identity");
        assertThat(j.queryForObject("select count(*) from report_quota_permits", Long.class)).isEqualTo(1);
        // Trusted fixture completion, not a public release or process-death proof.
        assertThat(j.update("delete from report_quota_permits where permit_id=?", permit)).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void quotaLastUserPermitSerializesBindAndInsertInBothOrders(boolean bindFirst) throws Exception {
        upgradeQuota();
        JdbcTemplate j = new JdbcTemplate(source);
        j.execute("insert into report_quota_permits select gen_random_uuid(),gen_random_uuid(),1,2,now(),'READ' from generate_series(1,3)");
        UUID unbound = UUID.randomUUID();
        j.update("insert into report_quota_permits values(?,gen_random_uuid(),1,null,now(),'READ')", unbound);
        String bind = "update report_quota_permits set actor_id=2 where permit_id='" + unbound + "'";
        String insert = "insert into report_quota_permits values(gen_random_uuid(),gen_random_uuid(),1,2,now(),'READ')";
        quotaCompetingStatements(bindFirst ? bind : insert, bindFirst ? insert : bind);
        assertThat(j.queryForObject("select count(*) from report_quota_permits where actor_id=2", Long.class)).isEqualTo(4);
        assertThat(j.queryForObject("select actor_id is not null from report_quota_permits where permit_id=?", Boolean.class, unbound)).isEqualTo(bindFirst);
    }

    @Test
    void quotaLastGlobalPermitCannotBeAllocatedTwiceAcrossPhysicalTransactions() throws Exception {
        upgradeQuota();
        JdbcTemplate j = new JdbcTemplate(source);
        j.execute("insert into report_quota_permits select gen_random_uuid(),gen_random_uuid(),1,null,now(),'READ' from generate_series(1,15)");
        String insert = "insert into report_quota_permits values(gen_random_uuid(),gen_random_uuid(),1,null,now(),'READ')";
        quotaCompetingStatements(insert, insert);
        assertThat(j.queryForObject("select count(*) from report_quota_permits", Long.class)).isEqualTo(16);
    }

    @Test
    void quotaMigrationFailureRollsBackNewObjectsAndPreservesOldContent() throws Exception {
        new JdbcTemplate(source).execute("create index idx_report_quota_open on users(id)");
        Object before = DonationBackupVerification.databaseFingerprint(source);
        assertThatThrownBy(this::upgradeQuota).isInstanceOf(RuntimeException.class);
        assertThat(DonationBackupVerification.databaseFingerprint(source)).isEqualTo(before);
    }

    private void upgradeQuota() {
        Flyway flyway = Flyway.configure().dataSource(source).locations(fresh
                ? new String[]{FreshPostgresMigrationStrategy.LOCATION, FreshPostgresUpgradeStrategy.UPGRADE_LOCATION}
                : new String[]{"classpath:db/migration"}).schemas("public").defaultSchema("public")
                .target(fresh ? FreshPostgresUpgradeStrategy.TARGET : "10").cleanDisabled(true)
                .baselineOnMigrate(false).validateOnMigrate(true).outOfOrder(false).load();
        if (fresh) {
            MockEnvironment env = new MockEnvironment();
            env.setActiveProfiles("postgres", "postgres-fresh-upgrade");
            new FreshPostgresUpgradeStrategy(env).migrate(flyway);
        } else {
            flyway.migrate();
        }
    }

    private void quotaCompetingStatements(String winner, String loser) throws Exception {
        var pool = Executors.newSingleThreadExecutor();
        CountDownLatch entered = new CountDownLatch(1);
        try (Connection first = source.getConnection(); Connection second = source.getConnection()) {
            first.setAutoCommit(false);
            second.setAutoCommit(false);
            JdbcTemplate a = new JdbcTemplate(new SingleConnectionDataSource(first, true));
            JdbcTemplate b = new JdbcTemplate(new SingleConnectionDataSource(second, true));
            a.execute("set local lock_timeout='10s'");
            b.execute("set local lock_timeout='10s'");
            int firstPid = a.queryForObject("select pg_backend_pid()", Integer.class);
            int secondPid = b.queryForObject("select pg_backend_pid()", Integer.class);
            assertThat(firstPid).isNotEqualTo(secondPid);
            a.execute(winner);
            var outcome = pool.submit(() -> {
                entered.countDown();
                try {
                    b.execute(loser);
                    second.commit();
                    return "UNEXPECTED_COMMIT";
                } catch (Exception error) {
                    second.rollback();
                    PSQLException sql = nativeError(error);
                    assertThat(sql.getSQLState()).isEqualTo("23514");
                    assertThat(ReportConstraintViolation.recognizedName(new ConstraintViolationException("Synthetic", sql,
                            sql.getServerErrorMessage().getConstraint()))).isNull();
                    return sql.getServerErrorMessage().getConstraint();
                }
            });
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
            boolean blocked = false;
            while (!blocked && System.nanoTime() < deadline) {
                blocked = Boolean.TRUE.equals(new JdbcTemplate(source).queryForObject("select ?=any(pg_blocking_pids(?))", Boolean.class, firstPid, secondPid));
            }
            assertThat(blocked).as("quota singleton blocks the competing native connection").isTrue();
            first.commit();
            assertThat(outcome.get(20, TimeUnit.SECONDS)).isEqualTo("ct_report_quota_capacity");
        } finally {
            pool.shutdownNow();
            assertThat(pool.awaitTermination(20, TimeUnit.SECONDS)).isTrue();
        }
    }

    private long insert(JdbcTemplate j, ReportTargetType type, UUID request, long reporter, Map<String, Object> overrides) {
        Map<String, Object> v = new LinkedHashMap<>();
        v.put("created_at", TIME); v.put("updated_at", TIME); v.put("record_origin", "MVP"); v.put("version", 0);
        v.put("reporter_id", reporter); v.put("target_type", type.name());
        long target = switch (type) { case CLAN_WEBSITE -> 101; case POST -> 201; case FAMILY_MEMBER -> 113; case FAMILY_RELATIONSHIP -> 501; };
        v.put("target_id", target); v.put("reason", "OTHER"); v.put("description", "Synthetic report details");
        v.put("status", "PENDING"); v.put("submitted_at", TIME); v.put("changed_at", TIME);
        v.put("clan_id", 1L); v.put("live_clan_id", 1L); v.put("concerns_owner", false);
        v.put("request_id", request); v.put("request_fingerprint", "a".repeat(64)); v.put("fingerprint_version", 1); v.put("fingerprint_key_id", "synthetic");
        v.put("open_target_type", type.name()); v.put("open_target_id", target);
        if (type == ReportTargetType.CLAN_WEBSITE || type == ReportTargetType.POST) {
            v.put("live_website_id", 101L);
            if (type == ReportTargetType.POST) { v.put("website_scope_id", 101L); v.put("live_post_id", target); }
        } else {
            v.put("tree_id", 11L); v.put("live_tree_id", 11L);
            v.put(type == ReportTargetType.FAMILY_MEMBER ? "live_member_id" : "live_relationship_id", target);
        }
        v.putAll(overrides);
        String parameters = String.join(",", Collections.nCopies(v.size(), "?"));
        return j.queryForObject("insert into reports(" + String.join(",", v.keySet()) + ") values(" + parameters + ") returning id", Long.class, v.values().toArray());
    }

    private long history(JdbcTemplate j, long report, String event, long version, long actor, OffsetDateTime at,
            String from, String to, boolean known, boolean conclusion, boolean scrub) {
        long audit = j.queryForObject("insert into audit_logs(created_at,updated_at,actor_id,action,entity_type,entity_id,details) "
                + "values(now(),now(),?,?,'REPORT',?,?) returning id", Long.class, actor, "REPORT_" + event, report, "{\"version\":" + version + "}");
        String slot = switch (event) { case "SUBMITTED" -> "SUBMIT"; case "REVIEW_STARTED" -> "START"; case "CONCLUDED" -> "CONCLUDE"; default -> null; };
        long h = j.queryForObject("insert into report_histories(created_at,updated_at,report_id,actor_id,audit_id,event_type,lifecycle_slot,report_version,"
                + "occurred_at,from_status,to_status,owner_id,observed_target_version,provenance,policy_version,outcome_code,reviewed_target_version,current_target_version,note) "
                + "values(now(),now(),?,?,?,?,?,?,?,?,?,3,0,?,?,?,?,?,?) returning id", Long.class, report, actor, audit, event, slot, version, at,
                from, to, known ? "SUFFICIENT" : "UNKNOWN", known ? "SYNTHETIC_TEST_ONLY" : null,
                conclusion ? "NO_VIOLATION" : null, conclusion ? 0L : null, conclusion ? 0L : null,
                conclusion ? "Synthetic reviewer conclusion" : null);
        return h;
    }

    private void actor(JdbcTemplate j, long history, long actor, String kind) {
        j.update("insert into report_context_actors(created_at,updated_at,history_id,actor_id,actor_kind) values(now(),now(),?,?,?)", history, actor, kind);
    }

    private void seal(JdbcTemplate j, long history) { j.update("update report_histories set context_sealed=true where id=?", history); }

    void start(JdbcTemplate j, long id) {
        j.update("update reports set status='REVIEWING',version=1,changed_at=?,reviewer_id=3,review_started_at=? where id=?", TIME.plusSeconds(1), TIME.plusSeconds(1), id);
        long h = history(j, id, "REVIEW_STARTED", 1, 3, TIME.plusSeconds(1), "PENDING", "REVIEWING", true, false, false);
        actor(j, h, 2, "REPORTER"); seal(j, h);
    }

    void reject(JdbcTemplate j, long id) {
        j.update("update reports set status='REJECTED',version=2,changed_at=?,outcome_code='NO_VIOLATION',open_target_type=null,open_target_id=null where id=?", TIME.plusSeconds(2), id);
        long h = history(j, id, "CONCLUDED", 2, 3, TIME.plusSeconds(2), "REVIEWING", "REJECTED", true, true, false);
        actor(j, h, 2, "REPORTER"); seal(j, h);
    }

    private <T> T transaction(Function<JdbcTemplate, T> work) {
        TransactionTemplate tx = new TransactionTemplate(new DataSourceTransactionManager(source));
        tx.setTimeout(15);
        return tx.execute(status -> work.apply(new JdbcTemplate(source)));
    }

    private void assertEmptyCommands() {
        JdbcTemplate j = new JdbcTemplate(source);
        for (String table : List.of("reports", "report_histories", "report_context_actors", "audit_logs")) {
            assertThat(j.queryForObject("select count(*) from " + table, Long.class)).isZero();
        }
    }

    private void rejected(Runnable command, String state, String constraint) {
        PSQLException sql = nativeError(catchThrowable(command::run));
        assertThat(sql.getSQLState()).isEqualTo(state);
        assertThat(sql.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
        String recognized = ReportConstraintViolation.recognizedName(new ConstraintViolationException("Synthetic", sql, constraint));
        if ((state.equals("23503") || state.equals("23505")) && !constraint.startsWith("pk_report_quota")) { assertThat(recognized).isEqualTo(constraint); }
        else { assertThat(recognized).isNull(); }
    }

    private PSQLException nativeError(Throwable error) {
        Throwable current = error;
        while (current != null && !(current instanceof PSQLException)) { current = current.getCause(); }
        assertThat(current).as("native PostgreSQL exception").isInstanceOf(PSQLException.class);
        return (PSQLException) current;
    }

    private DataSource database() {
        String name = "report01b_" + UUID.randomUUID().toString().replace("-", "");
        new JdbcTemplate(server).execute("create database " + name);
        return new DriverManagerDataSource(prefix + name, "vl_donation01f", "");
    }

    private String databaseName(DataSource data) throws Exception {
        try (Connection c = data.getConnection()) { String url = c.getMetaData().getURL(); return url.substring(url.lastIndexOf('/') + 1); }
    }

    private void migrate(DataSource data, boolean lineage, boolean foundation) {
        Flyway flyway = Flyway.configure().dataSource(data).locations(lineage
                ? new String[]{FreshPostgresMigrationStrategy.LOCATION, FreshPostgresUpgradeStrategy.UPGRADE_LOCATION}
                : new String[]{"classpath:db/migration"}).schemas("public").defaultSchema("public")
                .target(lineage ? (foundation ? "5" : "4") : (foundation ? "8" : "7"))
                .cleanDisabled(true).baselineOnMigrate(false).validateOnMigrate(true).outOfOrder(false).load();
        // This suite deliberately verifies the immutable V8/fresh V5 foundation in isolation.
        flyway.migrate();
    }

    void fixture(JdbcTemplate j) {
        j.execute("insert into users(id,created_at,updated_at,email,password_hash,status,email_verified,phone_verified) "
                + "select i,now(),now(),'synthetic-report-'||i||'@example.test','unused','ACTIVE',false,false from generate_series(1,260) i");
        j.execute("insert into clans(id,created_at,updated_at,name,code,owner_id) values(1,now(),now(),'Synthetic','SYNTHETIC-REPORT-A',3),(2,now(),now(),'Synthetic','SYNTHETIC-REPORT-B',4)");
        j.execute("insert into family_trees(id,created_at,updated_at,clan_id,name) values(11,now(),now(),1,'Synthetic'),(22,now(),now(),2,'Synthetic')");
        j.execute("insert into family_members(id,created_at,updated_at,family_tree_id,full_name) values(111,now(),now(),11,'Synthetic'),(112,now(),now(),11,'Synthetic'),(113,now(),now(),11,'Synthetic'),(222,now(),now(),22,'Synthetic')");
        j.execute("insert into family_relationships(id,created_at,updated_at,family_tree_id,from_member_id,to_member_id,relationship_type,status,episode,canonical_key,source_note) "
                + "values(501,now(),now(),11,111,112,'SPOUSE','ACCEPTED',1,'synthetic-501','Synthetic source')");
        j.execute("insert into clan_websites(id,created_at,updated_at,clan_id,slug,title) values(101,now(),now(),1,'synthetic-report-a','Synthetic'),(102,now(),now(),2,'synthetic-report-b','Synthetic')");
        j.execute("insert into posts(id,created_at,updated_at,website_id,author_id,title,slug,status) values(201,now(),now(),101,5,'Synthetic','synthetic-post','DRAFT')");
    }

    private void pg(String executable, String... arguments) throws Exception {
        List<String> command = new ArrayList<>();
        command.add(Path.of(System.getenv("DONATION01F_PG_BIN"), executable + ".exe").toString());
        command.addAll(List.of(arguments));
        Process process = new ProcessBuilder(command).redirectErrorStream(true)
                .redirectOutput(output.resolve("report01b-" + UUID.randomUUID() + ".log").toFile()).start();
        if (!process.waitFor(30, TimeUnit.SECONDS)) { process.destroyForcibly(); throw new AssertionError("Owned backup tool timeout"); }
        assertThat(process.exitValue()).isZero();
    }

    private record Race(int pid, String result) {}
}
