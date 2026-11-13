package com.company.project.common.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FreshPostgresUpgradeStrategyTest {
    private final Flyway flyway = mock(Flyway.class);
    private final Configuration config = mock(Configuration.class);
    private final DataSource source = mock(DataSource.class);
    private final MockEnvironment environment = new MockEnvironment();

    @BeforeEach
    void fixture() {
        environment.setActiveProfiles("postgres", "postgres-fresh-upgrade");
        when(flyway.getConfiguration()).thenReturn(config);
        when(config.getLocations()).thenReturn(new Location[]{new Location(FreshPostgresMigrationStrategy.LOCATION),
                new Location(FreshPostgresUpgradeStrategy.UPGRADE_LOCATION)});
        when(config.getTarget()).thenReturn(MigrationVersion.fromVersion(FreshPostgresUpgradeStrategy.TARGET));
        when(config.getSchemas()).thenReturn(new String[]{"public"});
        when(config.getDefaultSchema()).thenReturn("public");
        when(config.getTable()).thenReturn("flyway_schema_history");
        when(config.isValidateOnMigrate()).thenReturn(true);
        when(config.isCleanDisabled()).thenReturn(true);
        when(config.getDataSource()).thenReturn(source);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-postgres", "no-opt-in", "both-fresh", "location", "schema", "table", "target", "baseline", "clean", "validate", "out-of-order"})
    void rejectsUnsafeConfigurationBeforeConnection(String option) throws Exception {
        switch (option) {
            case "no-postgres" -> environment.setActiveProfiles("postgres-fresh-upgrade");
            case "no-opt-in" -> environment.setActiveProfiles("postgres");
            case "both-fresh" -> environment.setActiveProfiles("postgres", "postgres-fresh", "postgres-fresh-upgrade");
            case "location" -> when(config.getLocations()).thenReturn(new Location[]{new Location("classpath:db/migration")});
            case "schema" -> when(config.getSchemas()).thenReturn(new String[]{"other"});
            case "table" -> when(config.getTable()).thenReturn("other_history");
            case "target" -> when(config.getTarget()).thenReturn(MigrationVersion.LATEST);
            case "baseline" -> when(config.isBaselineOnMigrate()).thenReturn(true);
            case "clean" -> when(config.isCleanDisabled()).thenReturn(false);
            case "validate" -> when(config.isValidateOnMigrate()).thenReturn(false);
            case "out-of-order" -> when(config.isOutOfOrder()).thenReturn(true);
            default -> throw new AssertionError("Unknown case");
        }
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class);
        verify(source, never()).getConnection();
        verify(flyway, never()).migrate();
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 17})
    void onlyPostgres16Accepted(int major) throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(major);
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class);
        verify(flyway, never()).migrate();
    }

    @Test
    void emptyTargetMayMigrateButDriverErrorCannotLeak() throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        ResultSet rows = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(16);
        when(c.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getLong(1)).thenReturn(0L);
        strategy().migrate(flyway);
        verify(flyway).migrate();
        when(source.getConnection()).thenThrow(new SQLException("SYNTHETIC-SENSITIVE-URL"));
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Unable to verify the fresh PostgreSQL upgrade target").hasNoCause();
    }

    @Test
    void twoIncrementalPayloadsAreByteIdentical() throws Exception {
        try (var legacy = new ClassPathResource("db/migration/V20__subscription_period_cancellation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V15__subscription_period_cancellation.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V18__tree_navigation_links.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V14__tree_navigation_links.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V16__cross_clan_links.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V13__cross_clan_links.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V15__clan_relationships.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V12__clan_relationships.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V14__restoration_workflow.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V11__restoration_workflow.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V13__platform_subscription_admin.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V10__platform_subscription_admin.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V5__clan_website_foundation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V2__clan_website_foundation.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V6__clan_website_posts.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V3__clan_website_posts.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V7__clan_website_sharing.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V4__clan_website_sharing.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V8__report_foundation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V5__report_foundation.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V9__report_quota_foundation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V6__report_quota_foundation.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V10__duplicate_review_workflow.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V7__duplicate_review_workflow.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V11__clan_role_codes.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V8__clan_role_codes.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
        try (var legacy = new ClassPathResource("db/migration/V12__subscription_foundation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V9__subscription_foundation.sql").getInputStream()) {
            assertThat(legacy.readAllBytes()).isEqualTo(fresh.readAllBytes());
        }
    }

    private FreshPostgresUpgradeStrategy strategy() {
        return new FreshPostgresUpgradeStrategy(environment);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15})
    void onlyExactOrderedFreshPrefixesThroughFifteenAreAccepted(int prefix) throws Exception {
        history(prefix, false);
        strategy().migrate(flyway);
        verify(flyway).migrate();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16})
    void emptyUnknownOrExtraHistoryCannotBroadenTheGuard(int prefix) throws Exception {
        history(prefix, true);
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class);
        verify(flyway, never()).migrate();
    }

    private void history(int prefix, boolean corrupt) throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        ResultSet existence = mock(ResultSet.class);
        ResultSet rows = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(16);
        when(c.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(existence, rows);
        when(existence.next()).thenReturn(true);
        when(existence.getLong(1)).thenReturn(1L);
        String[] scripts = {FreshPostgresMigrationStrategy.SCRIPT, FreshPostgresUpgradeStrategy.SCRIPT,
            FreshPostgresUpgradeStrategy.POST_SCRIPT, FreshPostgresUpgradeStrategy.SHARING_SCRIPT,
            FreshPostgresUpgradeStrategy.REPORT_SCRIPT, FreshPostgresUpgradeStrategy.REPORT_QUOTA_SCRIPT,
            FreshPostgresUpgradeStrategy.DUPLICATE_REVIEW_SCRIPT, FreshPostgresUpgradeStrategy.CLAN_ROLE_SCRIPT,
            FreshPostgresUpgradeStrategy.SUBSCRIPTION_SCRIPT, FreshPostgresUpgradeStrategy.ADMIN_SCRIPT,
            FreshPostgresUpgradeStrategy.RESTORATION_SCRIPT, FreshPostgresUpgradeStrategy.CLAN_RELATIONSHIP_SCRIPT,
            FreshPostgresUpgradeStrategy.CROSS_CLAN_LINK_SCRIPT, FreshPostgresUpgradeStrategy.TREE_NAVIGATION_SCRIPT,
            FreshPostgresUpgradeStrategy.SUBSCRIPTION_CANCELLATION_SCRIPT};
        int[] position = {-1};
        when(rows.next()).thenAnswer(call -> ++position[0] < prefix);
        when(rows.getString(1)).thenAnswer(call -> Integer.toString(position[0] + 1));
        when(rows.getString(2)).thenReturn("SQL");
        when(rows.getBoolean(4)).thenReturn(true);
        when(rows.getString(3)).thenAnswer(call -> corrupt || position[0] >= scripts.length ? "UNKNOWN.sql" : scripts[position[0]]);
    }
}
