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
class SuccessionMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({"migration,44,45", "committee-local-migration,44,45", "local-donation-migration,44,45",
            "fresh-upgrades,40,41", "local-donation-fresh-upgrades,41,42"})
    void upgradePreservesHistoryAndEnforcesScopeEpochQuorumStateAndCompletion(String location, String previous, String target) {
        JdbcTemplate admin = new JdbcTemplate(source("postgres"));
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("heritage_test");
        assertThat(admin.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isBetween(160000, 169999);
        String name = "succession_it_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + name);
        try {
            var data = source(name);
            migrate(data, location, previous);
            JdbcTemplate jdbc = new JdbcTemplate(data);
            var history = jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank");
            jdbc.update("insert into users(id,email,password_hash,status,created_at,updated_at) values "
                    + "(90001,'owner@native.test','unused','ACTIVE',now(),now()),"
                    + "(90002,'candidate@native.test','unused','ACTIVE',now(),now()),"
                    + "(90003,'requester@native.test','unused','ACTIVE',now(),now())");
            jdbc.update("insert into clans(id,owner_id,name,code,created_at,updated_at) values "
                    + "(90001,90001,'Clan one','S-NATIVE-1',now(),now()),(90002,90003,'Clan two','S-NATIVE-2',now(),now())");
            jdbc.update("insert into family_trees(id,clan_id,name,created_at,updated_at) values "
                    + "(90001,90001,'Tree one',now(),now()),(90002,90002,'Tree two',now(),now())");
            jdbc.update("insert into family_branches(id,tree_id,name) values (90001,90001,'Branch one'),(90002,90002,'Branch two')");
            assertThat(migrate(data, location, target)).isEqualTo(1);
            assertThat(jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank")
                    .subList(0, history.size())).isEqualTo(history);
            assertThat(jdbc.queryForObject("select ownership_version from clans where id=90001", Long.class)).isZero();
            assertThat(jdbc.queryForObject("select head_user_id from family_branches where id=90001", Long.class)).isNull();

            String plan = "insert into succession_plans(clan_id,branch_id,scope_key,holder_user_id,holder_version,revision,primary_user_id) "
                    + "values (90001,90002,'BRANCH_HEAD:90002',90001,0,1,90002)";
            failure(() -> jdbc.update(plan), "23514");
            jdbc.update("insert into succession_plans(id,clan_id,scope_key,holder_user_id,holder_version,revision,primary_user_id) "
                    + "values (90001,90002,'CLAN_OWNER',90003,0,1,90002)");
            String insert = "insert into succession_requests(id,clan_id,scope_key,owner_user_id,owner_version,holder_user_id,"
                    + "holder_version,candidate_user_id,requester_user_id,revision,status,trigger_type,description) "
                    + "values (?,90001,'CLAN_OWNER',90001,0,90001,0,90002,90003,1,'UNDER_REVIEW','DEATH','Signal only')";
            jdbc.update(insert, 90001);
            failure(() -> jdbc.update(insert, 90002), "23505");
            failure(() -> jdbc.update("update succession_requests set plan_id=90001,plan_version=0 where id=90001"), "23514");
            failure(() -> jdbc.update("update succession_requests set status='OBJECTION_WINDOW' where id=90001"), "23514");
            failure(() -> jdbc.update("update succession_requests set status='COMPLETED',completed_at=now() where id=90001"), "23514");
            jdbc.update("update clans set owner_id=90002 where id=90001");
            jdbc.update("update clans set owner_id=90001 where id=90001");
            assertThat(jdbc.queryForObject("select ownership_version from clans where id=90001", Long.class)).isEqualTo(2);
            jdbc.update("update family_branches set head_user_id=90001 where id=90001");
            jdbc.update("update family_branches set head_user_id=90002 where id=90001");
            jdbc.update("update family_branches set head_user_id=90001 where id=90001");
            assertThat(jdbc.queryForObject("select leadership_version from family_branches where id=90001", Long.class)).isEqualTo(3);
            jdbc.update("insert into succession_requests(id,clan_id,branch_id,scope_key,owner_user_id,owner_version,holder_user_id,"
                    + "holder_version,candidate_user_id,requester_user_id,revision,status,trigger_type,description) "
                    + "values (90003,90001,90001,'BRANCH_HEAD:90001',90001,2,90001,3,90002,90003,1,'UNDER_REVIEW','OTHER','Review')");
            failure(() -> jdbc.update("update succession_requests set status='COMPLETED',completed_at=now() where id=90003"), "23514");
            jdbc.update("update family_branches set head_user_id=90002 where id=90001");
            jdbc.update("update succession_requests set status='COMPLETED',completed_at=now() where id=90003");
            assertThat(jdbc.queryForObject("select owner_id from clans where id=90001", Long.class)).isEqualTo(90001);
            assertThat(jdbc.queryForObject("select status from succession_requests where id=90001", String.class)).isEqualTo("UNDER_REVIEW");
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
