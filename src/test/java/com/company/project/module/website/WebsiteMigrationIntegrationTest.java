package com.company.project.module.website;

import com.company.project.common.config.FreshPostgresMigrationStrategy;
import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import com.company.project.module.donation.DonationBackupVerification;
import com.company.project.support.MigrationHistoryAssertions;
import com.company.project.support.CurrentSchemaAssertions;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.UUID;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("postgres-concurrency")
class WebsiteMigrationIntegrationTest {
    private DataSource server;
    private String prefix;

    @BeforeEach
    void ownedClusterOnly() throws Exception {
        String url = System.getenv("DB_URL");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(focused|full|fresh_full)");
        assertThat(System.getenv("DB_USER")).isEqualTo("vl_donation01f");
        Path output = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
        assertThat(output.startsWith(Path.of(System.getenv("TEMP")).toRealPath())).isTrue();
        assertThat(output.getFileName().toString()).startsWith("vietlineage-donation01f-");
        server = new DriverManagerDataSource(url, "vl_donation01f", "");
        try (Connection c = server.getConnection(); var s = c.createStatement(); var rows = s.executeQuery("show data_directory")) {
            assertThat(c.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
            assertThat(rows.next()).isTrue();
            assertThat(Path.of(rows.getString(1)).toRealPath()).isEqualTo(output.resolve("pgdata").toRealPath());
        }
        prefix = url.substring(0, url.lastIndexOf('/') + 1);
    }

    @Test
    void coldStartAndReplayMatchCurrentSchemaAndPreserveRetiredHistory() throws Exception {
        DataSource legacy = database();
        legacy(legacy, "17").migrate();
        var retainedInvitations = CurrentSchemaAssertions.retainedInvitations(legacy);
        legacy(legacy, "latest").migrate();
        MigrationHistoryAssertions.matchesSqlInventory(new JdbcTemplate(legacy), "classpath:db/migration");
        DataSource fresh = database();
        Flyway upgraded = upgrade(fresh);
        guard().migrate(upgraded);
        MigrationHistoryAssertions.matchesSqlInventory(new JdbcTemplate(fresh), FreshPostgresMigrationStrategy.LOCATION,
                FreshPostgresUpgradeStrategy.UPGRADE_LOCATION);
        CurrentSchemaAssertions.currentSchemaMatchesAndRetiredHistoryRemains(legacy, fresh, retainedInvitations);
        Object before = DonationBackupVerification.databaseFingerprint(fresh);
        guard().migrate(upgraded);
        assertThat(upgraded.migrate().migrationsExecuted).isZero();
        assertThat(DonationBackupVerification.databaseFingerprint(fresh)).isEqualTo(before);
    }

    @Test
    void legacyAndFreshUpgradePreserveContentAndDependenciesButDoNotInventPublication() throws Exception {
        for (boolean fresh : new boolean[]{false, true}) {
            DataSource source = database();
            if (fresh) {
                Flyway baseline = Flyway.configure().dataSource(source).locations(FreshPostgresMigrationStrategy.LOCATION)
                        .target("1").schemas("public").defaultSchema("public").load();
                MockEnvironment env = new MockEnvironment();
                env.setActiveProfiles("postgres", "postgres-fresh");
                new FreshPostgresMigrationStrategy(env).migrate(baseline);
            } else {
                legacy(source, "4").migrate();
            }
            JdbcTemplate jdbc = new JdbcTemplate(source);
            jdbc.update("insert into users(id,created_at,updated_at,email,password_hash,status,email_verified,phone_verified) "
                    + "values(900001,now(),now(),'synthetic-website@example.test','unused','ACTIVE',false,false)");
            jdbc.update("insert into clans(id,created_at,updated_at,name,code,owner_id) values(900001,now(),now(),'Synthetic','SYNTHETIC-WEBSITE',900001)");
            jdbc.update("insert into clan_websites(id,created_at,updated_at,clan_id,slug,title,description,theme,is_published) "
                    + "values(900001,now(),now(),900001,'legacy-source','SYNTHETIC-LEGACY','SYNTHETIC-CONTENT','legacy-theme',true)");
            jdbc.update("insert into posts(id,created_at,updated_at,website_id,author_id,title,status,content) "
                    + "values(900001,now(),now(),900001,900001,'SYNTHETIC-POST','PUBLISHED','Preserve')");
            jdbc.update("insert into access_codes(id,created_at,updated_at,website_id,code,is_active) "
                    + "values(900001,now(),now(),900001,'synthetic-legacy-code',true)");
            if (fresh) {
                guard().migrate(upgrade(source));
            } else {
                legacy(source, "5").migrate();
            }
            assertThat(jdbc.queryForObject("select description from clan_websites where id=900001", String.class)).isEqualTo("SYNTHETIC-CONTENT");
            assertThat(jdbc.queryForObject("select theme from clan_websites where id=900001", String.class)).isEqualTo("legacy-theme");
            assertThat(jdbc.queryForObject("select is_published from clan_websites where id=900001", Boolean.class)).isTrue();
            assertThat(jdbc.queryForObject("select published_owner_id from clan_websites where id=900001", Long.class)).isNull();
            assertThat(jdbc.queryForObject("select count(*) from posts where website_id=900001", Long.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from access_codes where website_id=900001", Long.class)).isEqualTo(1);
            // The later theme migration deliberately retains an unvalidated FK for legacy themes.
            assertThat(jdbc.queryForList("select conname from pg_constraint where conrelid='clan_websites'::regclass "
                    + "and not convalidated order by conname", String.class))
                    .isEqualTo(fresh ? List.of("fk_website_theme_code") : List.of());
            assertThatThrownBy(() -> jdbc.update("insert into clan_websites(created_at,updated_at,clan_id,slug) values(now(),now(),900001,'other')"))
                    .hasRootCauseInstanceOf(PSQLException.class).satisfies(error -> nativeConstraint(error, "23505", "uk_clan_websites_clan"));
            assertThatThrownBy(() -> jdbc.update("update clan_websites set version=-1 where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_website_version"));
            assertThatThrownBy(() -> jdbc.update("update clan_websites set published_owner_id=900001 where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_website_publication"));
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"legacy", "baseline", "nonempty", "other-schema", "function", "failed", "unknown-history"})
    void unsafeTargetsAreRefusedBeforeMutation(String kind) throws Exception {
        DataSource source = database();
        JdbcTemplate jdbc = new JdbcTemplate(source);
        switch (kind) {
            case "legacy" -> legacy(source, "4").migrate();
            case "baseline" -> legacy(source, "4").baseline();
            case "nonempty" -> jdbc.execute("create table public.synthetic_guard(value integer)");
            case "other-schema" -> jdbc.execute("create schema pgx_website;create table pgx_website.synthetic_guard(value integer)");
            case "function" -> jdbc.execute("create function public.synthetic_guard() returns integer language sql as $$ select 1 $$");
            case "failed", "unknown-history" -> {
                guard().migrate(upgrade(source));
                if ("failed".equals(kind)) {
                    jdbc.update("update flyway_schema_history set success=false where version='2'");
                } else {
                    jdbc.update("update flyway_schema_history set script='UNKNOWN.sql' where version='2'");
                }
            }
            default -> throw new AssertionError("Unknown guard case");
        }
        Object before = DonationBackupVerification.databaseFingerprint(source);
        assertThatThrownBy(() -> guard().migrate(upgrade(source))).isInstanceOf(IllegalStateException.class);
        assertThat(DonationBackupVerification.databaseFingerprint(source)).isEqualTo(before);
    }

    @Test
    void checksumDriftIsNotRepaired() throws Exception {
        DataSource source = database();
        guard().migrate(upgrade(source));
        new JdbcTemplate(source).update("update flyway_schema_history set checksum=checksum+1 where version='2'");
        Object before = DonationBackupVerification.databaseFingerprint(source);
        assertThatThrownBy(() -> guard().migrate(upgrade(source))).isInstanceOf(RuntimeException.class);
        assertThat(DonationBackupVerification.databaseFingerprint(source)).isEqualTo(before);
    }

    @Test
    void migrationFailureRollsBackAllWebsiteDdlOnBothLineages() throws Exception {
        for (boolean fresh : new boolean[]{false, true}) {
            DataSource source = database();
            if (fresh) {
                Flyway.configure().dataSource(source).locations(FreshPostgresMigrationStrategy.LOCATION)
                        .target("1").schemas("public").defaultSchema("public").load().migrate();
            } else {
                legacy(source, "4").migrate();
            }
            new JdbcTemplate(source).execute("create index idx_website_published_owner on users(id)");
            Object before = DonationBackupVerification.databaseFingerprint(source);
            assertThatThrownBy(() -> {
                if (fresh) {
                    guard().migrate(upgrade(source));
                } else {
                    legacy(source, "5").migrate();
                }
            }).isInstanceOf(RuntimeException.class);
            assertThat(DonationBackupVerification.databaseFingerprint(source)).isEqualTo(before);
        }
    }

    private DataSource database() {
        String name = "website01b_" + UUID.randomUUID().toString().replace("-", "");
        new JdbcTemplate(server).execute("create database " + name);
        return new DriverManagerDataSource(prefix + name, "vl_donation01f", "");
    }

    @Test
    void postUpgradePreservesLegacyRowsAndNativeUniqueChecksCannotBeBypassed() throws Exception {
        for (boolean fresh : new boolean[]{false, true}) {
            DataSource source = database();
            if (fresh) {
                Flyway.configure().dataSource(source).locations(FreshPostgresMigrationStrategy.LOCATION,
                        FreshPostgresUpgradeStrategy.UPGRADE_LOCATION).target("2").schemas("public").defaultSchema("public").load().migrate();
            } else {
                legacy(source, "5").migrate();
            }
            JdbcTemplate jdbc = new JdbcTemplate(source);
            postFixture(jdbc);
            jdbc.update("insert into post_properties(id,created_at,updated_at,post_id,property_key,property_value) "
                    + "values(900001,now(),now(),900001,'synthetic','preserve')");
            Object oldColumns = jdbc.queryForList("select id,created_at,updated_at,website_id,author_id,title,slug,content,excerpt,cover_image_url,status from posts order by id");
            if (fresh) {
                guard().migrate(upgrade(source));
            } else {
                legacy(source, "6").migrate();
            }
            assertThat(jdbc.queryForList("select id,created_at,updated_at,website_id,author_id,title,slug,content,excerpt,cover_image_url,status from posts order by id")).isEqualTo(oldColumns);
            assertThat(jdbc.queryForObject("select count(*) from posts where version=0 and published_at is null and published_owner_id is null "
                    + "and published_audience_epoch is null and published_version is null", Long.class)).isEqualTo(3);
            assertThat(jdbc.queryForObject("select property_value from post_properties where id=900001", String.class)).isEqualTo("preserve");
            assertThat(jdbc.queryForObject("select count(*) from pg_constraint where conrelid='posts'::regclass and not convalidated", Long.class)).isZero();
            assertThat(jdbc.queryForObject("select count(*) from pg_constraint where conrelid='posts'::regclass and contype='f' and confdeltype='c'", Long.class)).isZero();
            assertThatThrownBy(() -> jdbc.update("insert into posts(created_at,updated_at,website_id,author_id,title,slug,status) "
                    + "values(now(),now(),900001,900001,'Synthetic','legacy-unique','DRAFT')"))
                    .satisfies(error -> nativeConstraint(error, "23505", "uk_posts_website_slug"));
            jdbc.update("update posts set status='DELETED' where id=900001");
            assertThatThrownBy(() -> jdbc.update("insert into posts(created_at,updated_at,website_id,author_id,title,slug,status) "
                    + "values(now(),now(),900001,900001,'Synthetic','legacy-unique','DRAFT')"))
                    .satisfies(error -> nativeConstraint(error, "23505", "uk_posts_website_slug"));
            assertThatThrownBy(() -> jdbc.update("update posts set version=-1 where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_posts_version"));
            assertThatThrownBy(() -> jdbc.update("update posts set published_at=now() where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_posts_publication"));
            assertThatThrownBy(() -> jdbc.update("update posts set version=1,published_at=now(),published_owner_id=900001,published_version=1,"
                    + "published_audience_epoch=0,content=null where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_posts_reviewed_content"));
            jdbc.update("update posts set version=1,published_at=now(),published_owner_id=900001,published_version=1,published_audience_epoch=0 where id=900001");
            assertThatThrownBy(() -> jdbc.update("update posts set published_version=2 where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_posts_publication"));
            assertThatThrownBy(() -> jdbc.update("update posts set published_audience_epoch=-1 where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_posts_publication"));
            assertThatThrownBy(() -> jdbc.update("update posts set published_owner_id=9223372036854775807 where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23503", "fk_posts_published_owner"));
        }
    }

    @Test
    void duplicateLegacySlugsRefuseUpgradeAtomicallyWithoutRenamingOrRemovingContent() throws Exception {
        for (boolean fresh : new boolean[]{false, true}) {
            DataSource source = database();
            if (fresh) {
                Flyway.configure().dataSource(source).locations(FreshPostgresMigrationStrategy.LOCATION,
                        FreshPostgresUpgradeStrategy.UPGRADE_LOCATION).target("2").schemas("public").defaultSchema("public").load().migrate();
            } else {
                legacy(source, "5").migrate();
            }
            JdbcTemplate jdbc = new JdbcTemplate(source);
            postFixture(jdbc);
            jdbc.update("update posts set slug='legacy-unique' where id=900002");
            Object before = DonationBackupVerification.databaseFingerprint(source);
            assertThatThrownBy(() -> {
                if (fresh) {
                    guard().migrate(upgrade(source));
                } else {
                    legacy(source, "6").migrate();
                }
            }).isInstanceOf(RuntimeException.class);
            assertThat(DonationBackupVerification.databaseFingerprint(source)).isEqualTo(before);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"failed-v3", "unknown-v3", "extra-v4", "checksum-v3"})
    void newPostHistoryCannotBroadenGuardOrRepairChecksums(String kind) throws Exception {
        DataSource source = database();
        guard().migrate(upgrade(source));
        JdbcTemplate jdbc = new JdbcTemplate(source);
        switch (kind) {
            case "failed-v3" -> jdbc.update("update flyway_schema_history set success=false where version='3'");
            case "unknown-v3" -> jdbc.update("update flyway_schema_history set script='UNKNOWN.sql' where version='3'");
            case "extra-v4" -> jdbc.update("update flyway_schema_history set script='UNKNOWN.sql' where version='4'");
            case "checksum-v3" -> jdbc.update("update flyway_schema_history set checksum=checksum+1 where version='3'");
            default -> throw new AssertionError("Unknown history case");
        }
        Object before = DonationBackupVerification.databaseFingerprint(source);
        assertThatThrownBy(() -> guard().migrate(upgrade(source))).isInstanceOf(RuntimeException.class);
        assertThat(DonationBackupVerification.databaseFingerprint(source)).isEqualTo(before);
    }

    private void postFixture(JdbcTemplate jdbc) {
        jdbc.update("insert into users(id,created_at,updated_at,email,password_hash,status,email_verified,phone_verified) "
                + "values(900001,now(),now(),'synthetic-post@example.test','unused','ACTIVE',false,false)");
        jdbc.update("insert into clans(id,created_at,updated_at,name,code,owner_id) values(900001,now(),now(),'Synthetic','SYNTHETIC-POST',900001)");
        jdbc.update("insert into clan_websites(id,created_at,updated_at,clan_id,slug,title,description,theme,is_published) "
                + "values(900001,now(),now(),900001,'legacy-website','Synthetic','Preserve','DEFAULT',false)");
        jdbc.update("insert into posts(id,created_at,updated_at,website_id,author_id,title,slug,content,cover_image_url,status) "
                + "values(900001,now(),now(),900001,900001,'Synthetic','legacy-unique','Preserve','https://invalid.test/preserve','PUBLISHED'),"
                + "(900002,now(),now(),900001,900001,'Synthetic',null,'Preserve',null,null),"
                + "(900003,now(),now(),900001,900001,'Synthetic',null,'Preserve',null,'DRAFT')");
    }

    @Test
    void sharingUpgradePreservesLegacySecretsAndLogsWithoutInventingTrust() throws Exception {
        for (boolean fresh : new boolean[]{false, true}) {
            DataSource source = database();
            if (fresh) {
                Flyway.configure().dataSource(source).locations(FreshPostgresMigrationStrategy.LOCATION,
                        FreshPostgresUpgradeStrategy.UPGRADE_LOCATION).target("3").schemas("public").defaultSchema("public").load().migrate();
            } else {
                legacy(source, "6").migrate();
            }
            JdbcTemplate jdbc = new JdbcTemplate(source);
            postFixture(jdbc);
            jdbc.update("insert into access_codes(id,created_at,updated_at,website_id,code,note,max_uses,used_count,expires_at,is_active) "
                    + "values(900001,now(),now(),900001,'synthetic-legacy-code','Preserve',7,2,'2026-12-01 09:00:00',true)");
            jdbc.update("insert into access_logs(created_at,updated_at,access_code_id,ip_address,user_agent) "
                    + "values(now(),now(),900001,'synthetic-peer','synthetic-agent')");
            var before = jdbc.queryForMap("select code,note,max_uses,used_count,expires_at,is_active from access_codes where id=900001");
            if (fresh) {
                guard().migrate(upgrade(source));
            } else {
                legacy(source, "7").migrate();
            }
            assertThat(jdbc.queryForMap("select code,note,max_uses,used_count,expires_at,is_active from access_codes where id=900001")).isEqualTo(before);
            assertThat(jdbc.queryForObject("select trusted_issuance from access_codes where id=900001", Boolean.class)).isFalse();
            assertThat(jdbc.queryForObject("select code_digest from access_codes where id=900001", String.class)).isNull();
            assertThat(jdbc.queryForObject("select count(*) from access_logs where access_code_id=900001", Long.class)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from website_access_grants", Long.class)).isZero();
            assertThat(jdbc.queryForObject("select count(*) from website_access_budgets", Long.class)).isEqualTo(129);
            assertThatThrownBy(() -> jdbc.update("update access_codes set trusted_issuance=true where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_website_code_identity"));
        }
    }

    @Test
    void sharingConstraintsRejectDuplicateDigestWrongScopeAndInvalidTimeNatively() throws Exception {
        for (boolean fresh : new boolean[]{false, true}) {
            DataSource source = database();
            if (fresh) {
                guard().migrate(upgrade(source));
            } else {
                legacy(source, "7").migrate();
            }
            JdbcTemplate jdbc = new JdbcTemplate(source);
            postFixture(jdbc);
            jdbc.update("insert into clans(id,created_at,updated_at,name,code,owner_id) values(900002,now(),now(),'Synthetic','OTHER-SYNTHETIC',900001)");
            jdbc.update("insert into clan_websites(id,created_at,updated_at,clan_id,slug) values(900002,now(),now(),900002,'other-synthetic')");
            jdbc.update("insert into access_codes(id,created_at,updated_at,website_id,trusted_issuance,code_digest,issued_at,valid_until,"
                    + "issuing_owner_id,issued_audience_epoch,issued_access_epoch,max_uses,used_count,is_active) "
                    + "values(900001,now(),now(),900001,true,repeat('a',64),now(),now()+interval '1 day',900001,0,0,1,0,true)");
            assertThatThrownBy(() -> jdbc.update("insert into access_codes(created_at,updated_at,website_id,code_digest) "
                    + "values(now(),now(),900001,repeat('a',64))"))
                    .satisfies(error -> nativeConstraint(error, "23505", "uk_access_codes_digest"));
            assertThatThrownBy(() -> jdbc.update("update access_codes set used_count=2 where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_access_codes_modern"));
            assertThatThrownBy(() -> jdbc.update("update access_codes set valid_until=now()+interval '2 days' where id=900001"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_website_code_identity"));
            String grant = "insert into website_access_grants(website_id,access_code_id,token_digest,issued_at,expires_at,audience_epoch,access_epoch) ";
            jdbc.update(grant + "values(900001,900001,repeat('b',64),now(),now()+interval '1 minute',0,0)");
            assertThatThrownBy(() -> jdbc.update(grant + "values(900001,900001,repeat('b',64),now(),now()+interval '1 minute',0,0)"))
                    .satisfies(error -> nativeConstraint(error, "23505", "uk_website_grants_digest"));
            assertThatThrownBy(() -> jdbc.update(grant + "values(900002,900001,repeat('c',64),now(),now()+interval '1 minute',0,0)"))
                    .satisfies(error -> nativeConstraint(error, "23503", "fk_website_grants_code_scope"));
            assertThatThrownBy(() -> jdbc.update(grant + "values(900001,900001,repeat('c',64),now(),now()+interval '16 minutes',0,0)"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_website_grants_validity"));
            assertThatThrownBy(() -> jdbc.update("insert into website_access_budgets(id) values(129)"))
                    .satisfies(error -> nativeConstraint(error, "23514", "ck_website_budget_bound"));
            assertThat(jdbc.queryForList("select conname from pg_constraint where connamespace='public'::regnamespace "
                    + "and not convalidated order by conname", String.class))
                    .isEqualTo(fresh ? List.of("fk_website_theme_code") : List.of());
        }
    }

    @Test
    void sharingMigrationFailureRollsBackOnlyItsOwnDdlAndData() throws Exception {
        for (boolean fresh : new boolean[]{false, true}) {
            DataSource source = database();
            if (fresh) {
                Flyway.configure().dataSource(source).locations(FreshPostgresMigrationStrategy.LOCATION,
                        FreshPostgresUpgradeStrategy.UPGRADE_LOCATION).target("3").schemas("public").defaultSchema("public").load().migrate();
            } else {
                legacy(source, "6").migrate();
            }
            JdbcTemplate jdbc = new JdbcTemplate(source);
            jdbc.execute("create index idx_website_grants_expiry on users(id)");
            Object before = DonationBackupVerification.databaseFingerprint(source);
            assertThatThrownBy(() -> {
                if (fresh) {
                    guard().migrate(upgrade(source));
                } else {
                    legacy(source, "7").migrate();
                }
            }).isInstanceOf(RuntimeException.class);
            assertThat(DonationBackupVerification.databaseFingerprint(source)).isEqualTo(before);
        }
    }

    private Flyway legacy(DataSource source, String target) {
        return Flyway.configure().dataSource(source).locations("classpath:db/migration").target(target)
                .schemas("public").defaultSchema("public").baselineOnMigrate(false).cleanDisabled(true).load();
    }

    private Flyway upgrade(DataSource source) {
        return Flyway.configure().dataSource(source).locations(FreshPostgresMigrationStrategy.LOCATION,
                FreshPostgresUpgradeStrategy.UPGRADE_LOCATION).target(FreshPostgresUpgradeStrategy.TARGET).schemas("public").defaultSchema("public")
                .baselineOnMigrate(false).cleanDisabled(true).validateOnMigrate(true).outOfOrder(false).load();
    }

    private FreshPostgresUpgradeStrategy guard() {
        MockEnvironment env = new MockEnvironment();
        env.setActiveProfiles("postgres", "postgres-fresh-upgrade");
        return new FreshPostgresUpgradeStrategy(env);
    }

    private void nativeConstraint(Throwable error, String state, String constraint) {
        Throwable root = error;
        while (root.getCause() != null) {
            root = root.getCause();
        }
        assertThat(root).isInstanceOf(PSQLException.class);
        PSQLException sql = (PSQLException) root;
        assertThat(sql.getSQLState()).isEqualTo(state);
        assertThat(sql.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
    }
}
