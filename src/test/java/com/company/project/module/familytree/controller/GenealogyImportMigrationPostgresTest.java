package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.config.FreshPostgresUpgradeStrategy;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;

import java.sql.SQLException;
import java.util.UUID;

@Tag("postgres-concurrency")
@EnabledIfSystemProperty(named = "heritage.pg.enabled", matches = "true")
class GenealogyImportMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({
        "migration,45,46",
        "committee-local-migration,45,46",
        "local-donation-migration,45,46",
        "fresh-upgrades,41,42",
        "local-donation-fresh-upgrades,42,43"
    })
    void upgradePreservesEveryAppliedRowAndEnforcesAtomicTransferAndHistory(
            String location, String previous, String target) throws Exception {
        JdbcTemplate admin = new JdbcTemplate(source("postgres"));
        assertThat(admin.queryForObject("select current_user", String.class))
                .isEqualTo("heritage_test");
        assertThat(
                        admin.queryForObject(
                                "select current_setting('server_version_num')::integer",
                                Integer.class))
                .isBetween(160000, 169999);
        String db = "genealogy_import_it_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + db);
        try {
            var data = source(db);
            migrate(data, location, previous);
            var jdbc = new JdbcTemplate(data);
            var before =
                    jdbc.queryForList(
                            "select version,script,checksum,success from flyway_schema_history"
                                    + " order by installed_rank");
            jdbc.update(
                    "insert into users(id,email,password_hash,status,created_at,updated_at) values "
                        + "(90001,'source@import.test','unused','ACTIVE',now(),now()),(90002,'target@import.test','unused','ACTIVE',now(),now())");
            jdbc.update(
                    "insert into clans(id,owner_id,name,code,created_at,updated_at) values "
                        + "(90001,90001,'Source','IMPORT-NATIVE-B',now(),now()),(90002,90002,'Target','IMPORT-NATIVE-A',now(),now())");
            jdbc.update(
                    "insert into family_trees(id,clan_id,name,created_at,updated_at) values"
                            + " (90001,90001,'Source tree',now(),now()),(90002,90002,'Target"
                            + " tree',now(),now())");
            jdbc.update(
                    "insert into family_members(id,family_tree_id,full_name,created_at,updated_at)"
                        + " values (90001,90001,'Source ancestor',now(),now()),(90002,90002,'Target"
                        + " ancestor',now(),now()),(90003,90001,'Remaining B',now(),now())");
            assertThat(migrate(data, location, target)).isEqualTo(1);
            assertThat(
                            jdbc.queryForList(
                                            "select version,script,checksum,success from"
                                                + " flyway_schema_history order by installed_rank")
                                    .subList(0, before.size()))
                    .isEqualTo(before);
            jdbc.update(
                    "insert into"
                        + " genealogy_imports(id,source_clan_id,target_clan_id,source_tree_id,target_tree_id,source_owner_id,target_owner_id,source_owner_epoch,target_owner_epoch,status,source_disclosure_json)"
                        + " values (90001,90001,90002,90001,90002,90001,90002,0,0,'REVIEW','{}')");
            failure(
                    () ->
                            jdbc.update(
                                    "update genealogy_imports set target_tree_id=90001 where"
                                            + " id=90001"),
                    "23514");
            failure(
                    () ->
                            jdbc.update(
                                    "update genealogy_imports set"
                                        + " status='COMPLETED',preview_hash='x',source_confirmation='x',target_confirmation='x',result_json='{}'"
                                        + " where id=90001"),
                    "23514");
            failure(
                    () ->
                            jdbc.update(
                                    "update family_members set"
                                            + " imported_to_tree_id=90002,archived=true where"
                                            + " id=90001"),
                    "23514");
            try (var connection = data.getConnection()) {
                jdbc.update(
                        "insert into"
                            + " member_names(id,member_id,name_value,normalized_value,name_type,visibility,created_at,updated_at)"
                            + " values(90001,90001,'Original alias','original"
                            + " alias','ALIAS','RESTRICTED',now(),now())");
                connection.setAutoCommit(false);
                try (var statement = connection.createStatement()) {
                    statement.executeUpdate(
                            "insert into"
                                + " genealogy_import_mappings(import_id,kind,source_id,target_id,source_version,provenance_json)"
                                + " values(90001,'MEMBER',90001,90002,0,'{}')");
                    statement.executeUpdate(
                            "update family_members set imported_to_tree_id=90002,archived=true"
                                    + " where id=90001");
                    statement.executeUpdate(
                            "update genealogy_imports set"
                                + " status='COMPLETED',preview_hash='x',source_confirmation='x',target_confirmation='x',result_json='{}'"
                                + " where id=90001");
                }
                connection.commit();
            }
            failure(
                    () -> jdbc.update("update family_members set archived=false where id=90001"),
                    "23514");
            failure(
                    () ->
                            jdbc.update(
                                    "update family_members set full_name='Overwrite source history'"
                                            + " where id=90001"),
                    "23514");
            failure(() -> jdbc.update("delete from family_members where id=90001"), "23514");
            failure(
                    () -> jdbc.update("update member_names set member_id=90003 where id=90001"),
                    "23514");
            failure(
                    () ->
                            jdbc.update(
                                    "delete from genealogy_import_mappings where import_id=90001"),
                    "23514");
            failure(
                    () -> jdbc.update("update genealogy_imports set plan_json='{}' where id=90001"),
                    "23514");
            failure(
                    () ->
                            jdbc.update(
                                    "insert into"
                                        + " member_names(member_id,name_value,normalized_value,name_type,visibility,created_at,updated_at)"
                                        + " values(90001,'New alias','new"
                                        + " alias','ALIAS','RESTRICTED',now(),now())"),
                    "23514");
            jdbc.update("update family_members set full_name='B remains editable' where id=90003");
            assertThat(
                            jdbc.queryForObject(
                                    "select full_name from family_members where id=90003",
                                    String.class))
                    .isEqualTo("B remains editable");
            assertThat(jdbc.queryForObject("select owner_id from clans where id=90002", Long.class))
                    .isEqualTo(90002);
            assertThat(
                            jdbc.queryForObject(
                                    "select imported_to_tree_id from family_members where id=90001",
                                    Long.class))
                    .isEqualTo(90002);
        } finally {
            admin.execute("drop database " + db);
        }
    }

    private int migrate(DriverManagerDataSource source, String location, String target) {
        var config =
                Flyway.configure()
                        .dataSource(source)
                        .schemas("public")
                        .defaultSchema("public")
                        .target(target)
                        .cleanDisabled(true)
                        .validateOnMigrate(true);
        var flyway =
                (location.contains("fresh")
                                ? config.locations(
                                        "classpath:db/fresh-baseline", "classpath:db/" + location)
                                : config.locations("classpath:db/" + location))
                        .load();
        int executed = flyway.migrate().migrationsExecuted;
        flyway.validate();
        if (location.contains("fresh")
                && target.equals(
                        location.startsWith("local")
                                ? FreshPostgresUpgradeStrategy.LOCAL_TARGET
                                : FreshPostgresUpgradeStrategy.TARGET)) {
            var environment = new MockEnvironment();
            environment.setActiveProfiles(
                    location.startsWith("local")
                            ? new String[] {
                                "postgres",
                                "postgres-fresh-upgrade",
                                FreshPostgresUpgradeStrategy.LOCAL_PROFILE
                            }
                            : new String[] {"postgres", "postgres-fresh-upgrade"});
            new FreshPostgresUpgradeStrategy(environment).migrate(flyway);
        }
        return executed;
    }

    private DriverManagerDataSource source(String db) {
        return new DriverManagerDataSource(
                "jdbc:postgresql://127.0.0.1:15479/" + db, "heritage_test", "");
    }

    private void failure(Runnable operation, String state) {
        assertThatThrownBy(operation::run)
                .satisfies(
                        error -> {
                            Throwable cause = error;
                            while (!(cause instanceof SQLException) && cause.getCause() != null) {
                                cause = cause.getCause();
                            }
                            assertThat(cause).isInstanceOf(SQLException.class);
                            assertThat(((SQLException) cause).getSQLState()).isEqualTo(state);
                        });
    }
}
