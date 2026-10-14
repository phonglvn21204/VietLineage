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
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.SQLException;
import java.util.HexFormat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FreshPostgresMigrationStrategyTest {
    private final Flyway flyway = mock(Flyway.class);
    private final Configuration config = mock(Configuration.class);
    private final DataSource source = mock(DataSource.class);
    private final MockEnvironment env = new MockEnvironment();

    @BeforeEach
    void fixture() {
        env.setActiveProfiles("postgres", "postgres-fresh");
        when(flyway.getConfiguration()).thenReturn(config);
        when(config.getLocations()).thenReturn(new Location[]{new Location(FreshPostgresMigrationStrategy.LOCATION)});
        when(config.getSchemas()).thenReturn(new String[]{"public"});
        when(config.getDefaultSchema()).thenReturn("public");
        when(config.getTable()).thenReturn("flyway_schema_history");
        when(config.getTarget()).thenReturn(MigrationVersion.fromVersion("1"));
        when(config.isValidateOnMigrate()).thenReturn(true);
        when(config.isCleanDisabled()).thenReturn(true);
        when(config.getDataSource()).thenReturn(source);
    }

    @Test
    void requiresPostgresProfileSoSecurityValidatorsRemainActive() {
        env.setActiveProfiles("postgres-fresh");
        refusesSettings();
    }

    @ParameterizedTest
    @ValueSource(strings = {"classpath:db/migration", "filesystem:db/fresh-baseline"})
    void refusesDifferentMigrationLocations(String location) {
        when(config.getLocations()).thenReturn(new Location[]{new Location(location)});
        refusesSettings();
    }

    @Test
    void refusesMixedLocations() {
        when(config.getLocations()).thenReturn(new Location[]{new Location(FreshPostgresMigrationStrategy.LOCATION), new Location("classpath:db/migration")});
        refusesSettings();
    }

    @ParameterizedTest
    @ValueSource(strings = {"baseline", "no-validate", "allow-clean", "out-of-order", "schema", "table", "target"})
    void refusesUnsafeOverrides(String option) {
        switch (option) {
            case "baseline" -> when(config.isBaselineOnMigrate()).thenReturn(true);
            case "no-validate" -> when(config.isValidateOnMigrate()).thenReturn(false);
            case "allow-clean" -> when(config.isCleanDisabled()).thenReturn(false);
            case "out-of-order" -> when(config.isOutOfOrder()).thenReturn(true);
            case "schema" -> when(config.getSchemas()).thenReturn(new String[]{"other"});
            case "table" -> when(config.getTable()).thenReturn("another_history");
            case "target" -> when(config.getTarget()).thenReturn(MigrationVersion.LATEST);
            default -> throw new AssertionError("Unexpected fixture option");
        }
        refusesSettings();
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 17})
    void refusesDifferentPostgresMajor(int major) throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(major);
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Fresh PostgreSQL baseline requires PostgreSQL 16");
        verify(flyway, never()).migrate();
    }

    @Test
    void driverExceptionCannotExposeConnectionDetails() throws Exception {
        when(source.getConnection()).thenThrow(new SQLException("SENSITIVE-CONNECTION-MARKER"));
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Unable to verify the fresh PostgreSQL baseline target").hasNoCause();
        verify(flyway, never()).migrate();
    }

    @Test
    void consolidatedScriptContainsEveryProtectedSourceWithoutChangingSql() throws Exception {
        String script = new String(resource("db/fresh-baseline/" + FreshPostgresMigrationStrategy.SCRIPT), StandardCharsets.UTF_8);
        int previous = -1;
        for (String name : new String[]{"V1__baseline.sql", "V2__donation_foundation.sql", "V3__donation_financial_history.sql", "V4__donation_in_app_notifications.sql"}) {
            byte[] bytes = resource("db/migration/" + name);
            String digest = HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
            String body = new String(bytes, StandardCharsets.UTF_8).replace("\r\n", "\n").stripTrailing();
            String section = "-- Protected source: " + name + " SHA256=" + digest + "\nSET search_path = public;\n" + body;
            int index = script.indexOf(section);
            assertThat(index).isGreaterThan(previous);
            previous = index;
        }
    }

    private byte[] resource(String name) throws Exception {
        try (var input = new ClassPathResource(name).getInputStream()) {
            return input.readAllBytes();
        }
    }

    private FreshPostgresMigrationStrategy strategy() {
        return new FreshPostgresMigrationStrategy(env);
    }

    private void refusesSettings() {
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Fresh PostgreSQL baseline requires its protected profile/settings");
        verify(flyway, never()).migrate();
    }
}
