package com.company.project.module.restoration;

import com.company.project.common.config.FreshPostgresMigrationStrategy;
import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import com.company.project.module.donation.DonationBackupVerification;
import com.company.project.support.CurrentSchemaAssertions;
import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Opt-in only: the caller must create two EMPTY databases in its own PostgreSQL 16 TEMP cluster. */
@Tag("postgres-concurrency")
@EnabledIfEnvironmentVariable(named = "RESTORATION_NATIVE_VERIFY", matches = "true")
class RestorationPostgresMigrationTest {
    private static DriverManagerDataSource legacy;
    private static DriverManagerDataSource fresh;
    private static long legacyRequest;
    private static List<String> retainedInvitationSchema;

    @BeforeAll
    static void migrateOwnedDatabases() throws Exception {
        legacy = source("RESTORATION_NATIVE_LEGACY_URL");
        fresh = source("RESTORATION_NATIVE_FRESH_URL");
        for (var db : new DriverManagerDataSource[]{legacy, fresh}) {
            try (var connection = db.getConnection(); var statement = connection.createStatement()) {
                assertThat(connection.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
                try (var rows = statement.executeQuery("show data_directory")) {
                    assertThat(rows.next()).isTrue();
                    Path actual = Path.of(rows.getString(1)).toRealPath();
                    Path expected = Path.of(System.getenv("RESTORATION_NATIVE_ROOT")).resolve("data").toRealPath();
                    assertThat(expected.startsWith(Path.of(System.getenv("TEMP")).toRealPath())).isTrue();
                    assertThat(expected.getParent().getFileName().toString()).startsWith("vietlineage-restoration-native-");
                    assertThat(actual).isEqualTo(expected);
                }
                try (var rows = statement.executeQuery("select count(*) from pg_tables where schemaname='public'")) {
                    rows.next();
                    assertThat(rows.getInt(1)).isZero();
                }
            }
        }
        legacyFlyway("13").migrate();
        try (var connection = legacy.getConnection(); var statement = connection.createStatement()) {
            statement.execute("insert into media_assets(created_at,updated_at,media_type) values(now(),now(),'IMAGE')");
            try (var rows = statement.executeQuery("insert into restoration_requests(created_at,updated_at,original_media_id,status,note)"
                    + " values(now(),now(),(select max(id) from media_assets),'PENDING','legacy-preserved') returning id")) {
                rows.next();
                legacyRequest = rows.getLong(1);
            }
        }
        assertThat(legacyFlyway("14").migrate().migrationsExecuted).isEqualTo(1);
        legacyFlyway("17").migrate();
        retainedInvitationSchema = CurrentSchemaAssertions.retainedInvitations(legacy);
        legacyFlyway("latest").migrate();
        upgrade().migrate(freshFlyway());
    }

    @Test
    void chainsHaveEquivalentCurrentSchemaAndPreserveRetiredHistory() throws Exception {
        CurrentSchemaAssertions.currentSchemaMatchesAndRetiredHistoryRemains(legacy, fresh, retainedInvitationSchema);
    }

    @Test
    void legacyRowsStayIntactAndOutsideQueue() throws Exception {
        try (var connection = legacy.getConnection(); var statement = connection.createStatement();
                var rows = statement.executeQuery("select note,status,clan_id,quota_state,version from restoration_requests where id=" + legacyRequest)) {
            assertThat(rows.next()).isTrue();
            assertThat(rows.getString(1)).isEqualTo("legacy-preserved");
            assertThat(rows.getString(2)).isEqualTo("PENDING");
            assertThat(rows.getObject(3)).isNull();
            assertThat(rows.getObject(4)).isNull();
            assertThat(rows.getLong(5)).isZero();
        }
    }

    @Test
    void replayIsNoOpAndFreshGuardRejectsLegacyLineage() throws Exception {
        var before = DonationBackupVerification.databaseFingerprint(fresh);
        upgrade().migrate(freshFlyway());
        assertThat(freshFlyway().migrate().migrationsExecuted).isZero();
        assertThat(DonationBackupVerification.databaseFingerprint(fresh)).isEqualTo(before);
        assertThat(legacyFlyway("latest").migrate().migrationsExecuted).isZero();
        var wrong = Flyway.configure().dataSource(legacy)
                .locations(FreshPostgresMigrationStrategy.LOCATION, FreshPostgresUpgradeStrategy.UPGRADE_LOCATION)
                .target("11").schemas("public").defaultSchema("public").cleanDisabled(true).load();
        assertThatThrownBy(() -> upgrade().migrate(wrong)).isInstanceOf(IllegalStateException.class);
    }

    @Test
    void databaseRejectsPartialModernBinding() throws Exception {
        expectRejected("update restoration_requests set clan_id=-1 where id=" + legacyRequest, "23514");
    }

    @Test
    void databaseRejectsInvalidStatusAndAttempts() throws Exception {
        expectRejected("update restoration_requests set status='FUTURE_INVALID' where id=" + legacyRequest, "23514");
        expectRejected("update restoration_requests set attempt_count=4 where id=" + legacyRequest, "23514");
    }

    @Test
    void transitionsAreAppendOnly() throws Exception {
        try (var connection = legacy.getConnection(); var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            statement.execute("insert into restoration_request_transitions(request_id,version,status,quota_state,reason_code,recorded_at)"
                    + " values(" + legacyRequest + ",0,'PENDING','RESERVED','TEST',now())");
            var savepoint = connection.setSavepoint();
            assertThatThrownBy(() -> statement.execute("update restoration_request_transitions set reason_code='TAMPER'"))
                    .isInstanceOf(SQLException.class);
            connection.rollback(savepoint);
            assertThatThrownBy(() -> statement.execute("delete from restoration_request_transitions"))
                    .isInstanceOf(SQLException.class);
            connection.rollback();
        }
    }

    private void expectRejected(String sql, String state) throws Exception {
        try (var connection = legacy.getConnection(); var statement = connection.createStatement()) {
            connection.setAutoCommit(false);
            assertThatThrownBy(() -> statement.execute(sql)).isInstanceOfSatisfying(SQLException.class,
                    error -> assertThat(error.getSQLState()).isEqualTo(state));
            connection.rollback();
        }
    }

    private static DriverManagerDataSource source(String variable) {
        String url = System.getenv(variable);
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15448/restoration_[a-z0-9_]+");
        return new DriverManagerDataSource(url, "restoration_test", "");
    }

    private static Flyway legacyFlyway(String target) {
        return Flyway.configure().dataSource(legacy).locations("classpath:db/migration").target(target)
                .schemas("public").defaultSchema("public").cleanDisabled(true).load();
    }

    private static Flyway freshFlyway() {
        return Flyway.configure().dataSource(fresh)
                .locations(FreshPostgresMigrationStrategy.LOCATION, FreshPostgresUpgradeStrategy.UPGRADE_LOCATION)
                .target(FreshPostgresUpgradeStrategy.TARGET).schemas("public").defaultSchema("public").cleanDisabled(true).load();
    }

    private static FreshPostgresUpgradeStrategy upgrade() {
        var environment = new MockEnvironment();
        environment.setActiveProfiles("postgres", "postgres-fresh-upgrade");
        return new FreshPostgresUpgradeStrategy(environment);
    }
}
