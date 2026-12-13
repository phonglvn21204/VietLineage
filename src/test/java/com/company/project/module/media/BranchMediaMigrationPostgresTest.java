package com.company.project.module.media;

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
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.springframework.dao.DataIntegrityViolationException;

@Tag("postgres-concurrency")
@EnabledIfSystemProperty(named = "branch.pg.enabled", matches = "true")
class BranchMediaMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({"migration,48,49", "committee-local-migration,48,49", "local-donation-migration,48,49",
            "fresh-upgrades,44,45", "local-donation-fresh-upgrades,45,46"})
    void addsClassificationWithoutMovingLegacyAlbums(String location, String previous, String target) {
        JdbcTemplate admin = new JdbcTemplate(source("postgres"));
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("heritage_test");
        assertThat(admin.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isBetween(160000, 169999);
        String name = "branch_media_it_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + name);
        try {
            var data = source(name);
            migrate(data, location, previous);
            var jdbc = new JdbcTemplate(data);
            jdbc.update("insert into clans(created_at,updated_at,code,name) values(now(),now(),'FIXTURE','Fixture')");
            jdbc.update("insert into media_albums(created_at,updated_at,name,clan_id) select now(),now(),'Legacy album',id from clans");
            var before = jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank");
            assertThat(migrate(data, location, target)).isEqualTo(1);
            assertThat(jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank")
                    .subList(0, before.size())).isEqualTo(before);
            assertThat(jdbc.queryForObject("select count(*) from media_albums where branch_id is null and name='Legacy album'", Long.class)).isEqualTo(1);
            jdbc.update("insert into family_trees(created_at,updated_at,name,clan_id) select now(),now(),'Tree',id from clans");
            jdbc.update("insert into family_branches(tree_id,name) select id,'Branch' from family_trees");
            jdbc.update("update media_albums set branch_id=(select id from family_branches limit 1)");
            jdbc.update("insert into clans(created_at,updated_at,code,name) values(now(),now(),'OTHER','Other fixture')");
            assertThatThrownBy(() -> jdbc.update("update media_albums set clan_id=(select id from clans where code='OTHER')"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThatThrownBy(() -> jdbc.update("delete from family_branches"))
                    .isInstanceOf(DataIntegrityViolationException.class);
            assertThat(jdbc.queryForObject("select count(*) from pg_indexes where indexname in "
                    + "('idx_media_albums_clan_branch_id','idx_member_media_asset_member')", Integer.class)).isEqualTo(2);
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
