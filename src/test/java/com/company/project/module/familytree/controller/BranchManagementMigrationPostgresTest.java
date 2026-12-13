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
@EnabledIfSystemProperty(named = "branch.pg.enabled", matches = "true")
class BranchManagementMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({"migration,49,50", "committee-local-migration,49,50", "local-donation-migration,49,50",
            "fresh-upgrades,45,46", "local-donation-fresh-upgrades,46,47"})
    void addsDisabledGrantsAndScopedEventsWithoutChangingHistory(String location, String previous, String target) {
        JdbcTemplate admin = new JdbcTemplate(source("postgres"));
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("heritage_test");
        assertThat(admin.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isBetween(160000, 169999);
        String name = "branch_management_it_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + name);
        try {
            var data = source(name);
            migrate(data, location, previous);
            var jdbc = new JdbcTemplate(data);
            var before = jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank");
            assertThat(migrate(data, location, target)).isEqualTo(1);
            assertThat(jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank")
                    .subList(0, before.size())).isEqualTo(before);
            assertThat(jdbc.queryForObject("select column_default from information_schema.columns where table_schema='public' "
                    + "and table_name='family_branches' and column_name='management_enabled'", String.class)).isEqualTo("false");
            assertThat(jdbc.queryForObject("select count(*) from information_schema.columns where table_schema='public' "
                    + "and table_name='notification_rules' and column_name in ('dispatch_key','dispatch_at','dispatch_event_version')", Integer.class)).isEqualTo(3);
            assertThat(jdbc.queryForObject("select count(*) from pg_trigger where tgname in ('event_branch_scope_guard','branch_management_grant_reset')", Integer.class)).isEqualTo(2);
            assertThat(jdbc.queryForObject("select count(*) from pg_constraint where conname in ('fk_event_branch','uk_event_announcement_key','ck_event_announcement_metadata')", Integer.class)).isEqualTo(3);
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
        return new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:15479/" + database, "heritage_test", "");
    }
}
