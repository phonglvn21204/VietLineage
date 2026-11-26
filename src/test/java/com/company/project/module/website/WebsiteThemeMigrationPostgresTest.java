package com.company.project.module.website;

import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("postgres-concurrency")
class WebsiteThemeMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({"migration,27,28", "local-donation-migration,27,28", "committee-local-migration,27,28",
            "fresh-upgrades,23,24", "local-donation-fresh-upgrades,24,25"})
    void upgradePreservesHistoryAndLegacyDataAndEnforcesThemeReferences(String location, String oldTarget, String target) {
        String port = System.getProperty("website.theme.test.port", "15478");
        assertThat(port).matches("[0-9]{4,5}");
        String prefix = "jdbc:postgresql://127.0.0.1:" + port + "/";
        JdbcTemplate admin = new JdbcTemplate(new DriverManagerDataSource(prefix + "postgres", "theme_test", ""));
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("theme_test");
        String database = "theme_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + database);
        try {
            var source = new DriverManagerDataSource(prefix + database, "theme_test", "");
            var jdbc = new JdbcTemplate(source);
            String[] locations = location.contains("fresh")
                    ? new String[]{"classpath:db/fresh-baseline", "classpath:db/" + location}
                    : new String[]{"classpath:db/" + location};
            Flyway.configure().dataSource(source).locations(locations).target(oldTarget).cleanDisabled(true).load().migrate();
            var history = jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank");
            jdbc.update("insert into users(id,email,password_hash,full_name,status,created_at,updated_at) "
                    + "values(990001,'theme@example.test','unused','Synthetic','ACTIVE',now(),now())");
            jdbc.update("insert into clans(id,code,name,owner_id,created_at,updated_at) "
                    + "values(990001,'THEME-TEST','Synthetic',990001,now(),now())");
            jdbc.update("insert into clan_websites(id,clan_id,slug,title,description,theme,is_published,created_at,updated_at) "
                    + "values(990001,990001,'legacy-theme','Title','Description','legacy-theme',false,now(),now())");
            var migration = Flyway.configure().dataSource(source).locations(locations).target(target).cleanDisabled(true).load();
            assertThat(migration.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(jdbc.queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank")
                    .subList(0, history.size())).isEqualTo(history);
            assertThat(jdbc.queryForObject("select theme from clan_websites where id=990001", String.class)).isEqualTo("legacy-theme");
            assertThat(jdbc.queryForObject("select count(*) from website_themes", Long.class)).isEqualTo(5);
            jdbc.update("update clan_websites set theme='RONG_PHUONG',is_published=true,published_owner_id=990001,"
                    + "published_at=now(),published_audience_epoch=0 where id=990001");
            jdbc.update("update website_themes set active=false where code='RONG_PHUONG'");
            assertThat(jdbc.queryForObject("select theme from clan_websites where id=990001", String.class)).isEqualTo("RONG_PHUONG");
            assertThatThrownBy(() -> jdbc.update("update clan_websites set theme='UNKNOWN' where id=990001")).isInstanceOf(Exception.class);
            assertThatThrownBy(() -> jdbc.update("delete from website_themes where code='RONG_PHUONG'")).isInstanceOf(Exception.class);
            assertThatThrownBy(() -> jdbc.update("update website_themes set active=false where code='DEFAULT'")).isInstanceOf(Exception.class);
            migration.validate();
            assertThat(migration.migrate().migrationsExecuted).isZero();
        } finally {
            admin.execute("drop database " + database + " with (force)");
        }
    }
}
