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
        when(config.getTarget()).thenReturn(MigrationVersion.fromVersion("4"));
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
    }

    private FreshPostgresUpgradeStrategy strategy() {
        return new FreshPostgresUpgradeStrategy(environment);
    }
}
