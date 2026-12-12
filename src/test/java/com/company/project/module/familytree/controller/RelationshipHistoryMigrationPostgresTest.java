package com.company.project.module.familytree.controller;

import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@Tag("postgres-concurrency")
@EnabledIfSystemProperty(named = "relationship.pg.enabled", matches = "true")
class RelationshipHistoryMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({"migration,50,51", "committee-local-migration,50,51", "local-donation-migration,50,51",
            "fresh-upgrades,46,47", "local-donation-fresh-upgrades,47,48"})
    void addsHistoricalReasonWithoutChangingMigrationHistory(String location, String previous, String target) {
        JdbcTemplate admin = new JdbcTemplate(source("postgres"));
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("relationship_test");
        assertThat(admin.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isBetween(160000, 169999);
        String name = "relationship_history_it_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + name);
        try {
            var data = source(name);
            migrate(data, location, previous);
            var jdbc = new JdbcTemplate(data);
            var before = jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank");
            assertThat(migrate(data, location, target)).isEqualTo(1);
            assertThat(jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank")
                    .subList(0, before.size())).isEqualTo(before);
            assertThat(jdbc.queryForObject("select count(*) from information_schema.columns where table_schema='public' "
                    + "and table_name='family_relationships' and column_name='historical_record_reason' "
                    + "and is_nullable='YES'", Integer.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from pg_constraint "
                    + "where conname='ck_relationship_historical_record'", Integer.class)).isEqualTo(1);
            assertThat(migrate(data, location, target)).isZero();
        } finally {
            admin.execute("drop database " + name);
        }
    }

    private int migrate(DriverManagerDataSource data, String location, String target) {
        var config = Flyway.configure().dataSource(data).schemas("public").defaultSchema("public")
                .target(target).cleanDisabled(true).validateOnMigrate(true);
        Flyway flyway = (location.contains("fresh")
                ? config.locations("classpath:db/fresh-baseline", "classpath:db/" + location)
                : config.locations("classpath:db/" + location)).load();
        int executed = flyway.migrate().migrationsExecuted;
        flyway.validate();
        if (location.contains("fresh") && target.equals(location.startsWith("local")
                ? FreshPostgresUpgradeStrategy.LOCAL_TARGET : FreshPostgresUpgradeStrategy.TARGET)) {
            var environment = new MockEnvironment();
            environment.setActiveProfiles(location.startsWith("local")
                    ? new String[]{"postgres", "postgres-fresh-upgrade", FreshPostgresUpgradeStrategy.LOCAL_PROFILE}
                    : new String[]{"postgres", "postgres-fresh-upgrade"});
            new FreshPostgresUpgradeStrategy(environment).migrate(flyway);
        }
        return executed;
    }

    private DriverManagerDataSource source(String database) {
        return new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:15483/" + database, "relationship_test", "");
    }
}
