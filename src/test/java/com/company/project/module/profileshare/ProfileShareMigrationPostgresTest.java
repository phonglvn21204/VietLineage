package com.company.project.module.profileshare;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import java.util.UUID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("postgres-concurrency")
class ProfileShareMigrationPostgresTest {
    @ParameterizedTest
    @CsvSource({"migration,28,29", "local-donation-migration,28,29", "committee-local-migration,28,29",
            "fresh-upgrades,24,25", "local-donation-fresh-upgrades,25,26"})
    void upgradesEachLineageAndEnforcesSubjectAndRevocationConstraints(String location, String previous, String target) {
        String port = System.getProperty("profile.share.test.port", "15479");
        assertThat(port).matches("[0-9]{4,5}");
        String base = "jdbc:postgresql://127.0.0.1:" + port + "/";
        var admin = new JdbcTemplate(new DriverManagerDataSource(base + "postgres", "profileshare_test", ""));
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("profileshare_test");
        String database = "profileshare_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + database);
        try {
            var source = new DriverManagerDataSource(base + database, "profileshare_test", "");
            var jdbc = new JdbcTemplate(source);
            String[] locations = location.contains("fresh")
                    ? new String[]{"classpath:db/fresh-baseline", "classpath:db/" + location}
                    : new String[]{"classpath:db/" + location};
            Flyway.configure().dataSource(source).locations(locations).target(previous).cleanDisabled(true).load().migrate();
            var history = jdbc.queryForList("select version,checksum,success from flyway_schema_history order by installed_rank");
            jdbc.update("insert into users(id,email,password_hash,full_name,status,created_at,updated_at) "
                    + "values(990001,'share@example.test','unused','Synthetic','ACTIVE',now(),now())");
            var flyway = Flyway.configure().dataSource(source).locations(locations).target(target).cleanDisabled(true).load();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
            assertThat(jdbc.queryForList("select version,checksum,success from flyway_schema_history order by installed_rank")
                    .subList(0, history.size())).isEqualTo(history);
            String insert = "insert into profile_shares(user_id,created_by_id,selected_fields,token_hash) values(990001,990001,'fullName',?)";
            jdbc.update(insert, "a".repeat(64));
            assertThatThrownBy(() -> jdbc.update(insert, "b".repeat(64))).isInstanceOf(Exception.class);
            assertThatThrownBy(() -> jdbc.update("update profile_shares set user_id=null")).isInstanceOf(Exception.class);
            assertThatThrownBy(() -> jdbc.update("update profile_shares set token_hash='bad'")).isInstanceOf(Exception.class);
            jdbc.update("update profile_shares set token_hash=null");
            assertThat(jdbc.queryForObject("select count(*) from profile_shares where token_hash is null", Long.class)).isEqualTo(1);
            jdbc.update("delete from users where id=990001");
            assertThat(jdbc.queryForObject("select count(*) from profile_shares", Long.class)).isZero();
            flyway.validate();
            assertThat(flyway.migrate().migrationsExecuted).isZero();
        } finally {
            admin.execute("drop database " + database + " with (force)");
        }
    }
}
