package com.company.project.common.config;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.Configuration;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Arrays;
import lombok.RequiredArgsConstructor;

@Component
@Profile("postgres-fresh")
@RequiredArgsConstructor
public class FreshPostgresMigrationStrategy implements FlywayMigrationStrategy {
    public static final String LOCATION = "classpath:db/fresh-baseline";
    public static final String SCRIPT = "V1__vietlineage_fresh_baseline.sql";
    private final Environment environment;

    @Override
    public void migrate(Flyway flyway) {
        Configuration config = flyway.getConfiguration();
        if (!Arrays.asList(environment.getActiveProfiles()).contains("postgres")
                || config.getLocations().length != 1 || !LOCATION.equals(config.getLocations()[0].getDescriptor())
                || !"public".equals(config.getDefaultSchema()) || !Arrays.equals(config.getSchemas(), new String[]{"public"})
                || !MigrationVersion.fromVersion("1").equals(config.getTarget())
                || !"flyway_schema_history".equals(config.getTable()) || config.isBaselineOnMigrate()
                || !config.isValidateOnMigrate() || !config.isCleanDisabled() || config.isOutOfOrder()) {
            throw new IllegalStateException("Fresh PostgreSQL baseline requires its protected profile/settings");
        }
        try (Connection c = config.getDataSource().getConnection()) {
            c.setReadOnly(true);
            requireTarget(c);
        } catch (SQLException ex) {
            // Do not retain driver messages/causes containing connection or account details.
            throw new IllegalStateException("Unable to verify the fresh PostgreSQL baseline target");
        }
        // Validate checksum/replay via Flyway, never repair or baseline an existing history.
        flyway.migrate();
    }

    private void requireTarget(Connection c) throws SQLException {
        if (!"PostgreSQL".equals(c.getMetaData().getDatabaseProductName())
                || c.getMetaData().getDatabaseMajorVersion() != 16) {
            throw new IllegalStateException("Fresh PostgreSQL baseline requires PostgreSQL 16");
        }
        boolean history = count(c, "select count(*) from pg_catalog.pg_class r join pg_catalog.pg_namespace n on n.oid=r.relnamespace "
                + "where n.nspname='public' and r.relname='flyway_schema_history' and r.relkind='r'") == 1;
        if (history) {
            try (var statement = c.createStatement(); var rows = statement.executeQuery(
                    "select version,type,script,success from public.flyway_schema_history order by installed_rank")) {
                if (!rows.next() || !"1".equals(rows.getString(1)) || !"SQL".equals(rows.getString(2))
                        || !SCRIPT.equals(rows.getString(3)) || !rows.getBoolean(4) || rows.next()) {
                    throw existingTarget();
                }
            }
            return;
        }
        long objects = count(c, "select count(*) from pg_catalog.pg_class r join pg_catalog.pg_namespace n on n.oid=r.relnamespace "
                + "where n.nspname !~ '^pg_' and n.nspname<>'information_schema'")
                + count(c, "select count(*) from pg_catalog.pg_proc p join pg_catalog.pg_namespace n on n.oid=p.pronamespace "
                + "where n.nspname !~ '^pg_' and n.nspname<>'information_schema'")
                + count(c, "select count(*) from pg_catalog.pg_type t join pg_catalog.pg_namespace n on n.oid=t.typnamespace "
                + "where n.nspname !~ '^pg_' and n.nspname<>'information_schema'")
                + count(c, "select count(*) from pg_catalog.pg_namespace where nspname !~ '^pg_' "
                + "and nspname not in ('public','information_schema')");
        if (objects != 0) {
            throw existingTarget();
        }
    }

    private long count(Connection c, String sql) throws SQLException {
        try (var statement = c.createStatement(); var rows = statement.executeQuery(sql)) {
            if (!rows.next()) {
                throw existingTarget();
            }
            return rows.getLong(1);
        }
    }

    private IllegalStateException existingTarget() {
        return new IllegalStateException("Fresh baseline refuses existing schema or a different migration lineage");
    }
}
