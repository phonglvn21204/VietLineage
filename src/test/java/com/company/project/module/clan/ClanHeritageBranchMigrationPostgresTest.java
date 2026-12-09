package com.company.project.module.clan;

import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import java.sql.SQLException;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("postgres-concurrency")
@EnabledIfSystemProperty(named = "heritage.pg.enabled", matches = "true")
class ClanHeritageBranchMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({"migration,42,44", "committee-local-migration,42,44", "local-donation-migration,42,44",
            "fresh-upgrades,38,40", "local-donation-fresh-upgrades,39,41"})
    void everyHistoryPreservesAppliedRowsAndEnforcesNewReferences(String location, String previous, String target) {
        JdbcTemplate admin = new JdbcTemplate(source("postgres"));
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("heritage_test");
        assertThat(admin.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isBetween(160000, 169999);
        String name = "heritage_it_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + name);
        try {
            DriverManagerDataSource data = source(name);
            migrate(data, location, previous);
            JdbcTemplate jdbc = new JdbcTemplate(data);
            var before = jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank");
            jdbc.update("insert into clans(id,name,code,created_at,updated_at) values "
                    + "(90001,'Clan one','H-NATIVE-1',now(),now()),(90002,'Clan two','H-NATIVE-2',now(),now())");
            jdbc.update("insert into family_trees(id,clan_id,name,created_at,updated_at) values "
                    + "(90001,90001,'Tree one',now(),now()),(90002,90002,'Tree two',now(),now())");
            jdbc.update("insert into family_members(id,family_tree_id,full_name,created_at,updated_at) values "
                    + "(90001,90001,'Ancestor',now(),now()),(90002,90001,'Descendant',now(),now()),"
                    + "(90003,90002,'Foreign ancestor',now(),now())");
            assertThat(migrate(data, location, target)).isEqualTo(2);
            assertThat(jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank")
                    .subList(0, before.size())).isEqualTo(before);
            assertThat(jdbc.queryForObject("select count(*) from clan_heritage_profiles where configured=false", Long.class)).isEqualTo(2);
            assertThat(jdbc.queryForObject("select full_name from family_members where id=90001", String.class)).isEqualTo("Ancestor");
            long profile = jdbc.queryForObject("select id from clan_heritage_profiles where clan_id=90001", Long.class);
            jdbc.update("update clan_heritage_profiles set founder_member_id=90001 where id=?", profile);
            failure(() -> jdbc.update("update clan_heritage_profiles set founder_member_id=90003 where id=?", profile), "23514");
            jdbc.update("insert into locations(id,clan_id,name,location_type,visibility,created_at,updated_at) values "
                    + "(90001,90001,'Temple','CLAN_TEMPLE','PRIVATE',now(),now()),"
                    + "(90002,90002,'Foreign temple','CLAN_TEMPLE','PRIVATE',now(),now())");
            jdbc.update("insert into clan_heritage_locations(profile_id,location_id,kind) values (?,90001,'ANCESTRAL_TEMPLE')", profile);
            failure(() -> jdbc.update("insert into clan_heritage_locations(profile_id,location_id,kind) values (?,90002,'ANCESTRAL_TEMPLE')", profile), "23514");
            failure(() -> jdbc.update("delete from locations where id=90001"), "23503");
            jdbc.update("insert into family_branches(id,tree_id,root_member_id,name) values (90001,90001,90001,'First')");
            jdbc.update("insert into family_branches(id,tree_id,root_member_id,parent_branch_id,name) values (90002,90001,90002,90001,'Second')");
            failure(() -> jdbc.update("update family_branches set parent_branch_id=90002 where id=90001"), "23514");
            failure(() -> jdbc.update("update family_branches set status='ARCHIVED' where id=90001"), "23514");
            failure(() -> jdbc.update("insert into family_branches(tree_id,root_member_id,name) values (90001,90003,'Foreign')"), "23503");
            failure(() -> jdbc.update("update clan_heritage_profiles set clan_id=90002 where id=?", profile), "23514");
            assertThat(jdbc.queryForObject("select parent_branch_id from family_branches where id=90001", Long.class)).isNull();
            assertThat(jdbc.queryForObject("select founder_member_id from clan_heritage_profiles where id=?", Long.class, profile)).isEqualTo(90001);
        } finally {
            admin.execute("drop database " + name);
        }
    }

    private int migrate(DriverManagerDataSource source, String location, String target) {
        var config = Flyway.configure().dataSource(source).schemas("public").defaultSchema("public")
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

    private void failure(Runnable operation, String state) {
        assertThatThrownBy(operation::run).satisfies(error -> {
            Throwable cause = error;
            while (!(cause instanceof SQLException) && cause.getCause() != null) {
                cause = cause.getCause();
            }
            assertThat(cause).isInstanceOf(SQLException.class);
            assertThat(((SQLException) cause).getSQLState()).isEqualTo(state);
        });
    }
}
