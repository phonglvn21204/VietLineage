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
class BranchGraphScopeMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({"migration,46,47", "committee-local-migration,46,47", "local-donation-migration,46,47",
            "fresh-upgrades,42,43", "local-donation-fresh-upgrades,43,44"})
    void addsTraversalIndexesWithoutChangingExistingHistory(String location, String previous, String target) {
        JdbcTemplate admin = new JdbcTemplate(source("postgres"));
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("heritage_test");
        assertThat(admin.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isBetween(160000, 169999);
        String name = "branch_scope_it_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + name);
        try {
            var data = source(name);
            migrate(data, location, previous);
            var jdbc = new JdbcTemplate(data);
            var before = jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank");
            assertThat(migrate(data, location, target)).isEqualTo(1);
            assertThat(jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank")
                    .subList(0, before.size())).isEqualTo(before);
            var indexes = jdbc.queryForList("select indexdef from pg_indexes where schemaname='public' "
                    + "and indexname in ('idx_relationship_scope_from','idx_relationship_scope_to')", String.class);
            assertThat(indexes).hasSize(2).anyMatch(s -> s.contains("(family_tree_id, from_member_id, status, relationship_type, id)"))
                    .anyMatch(s -> s.contains("(family_tree_id, to_member_id, status, relationship_type, id)"));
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
