package com.company.project.module.familytree;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.config.FreshPostgresMigrationStrategy;
import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import com.company.project.module.donation.DonationBackupVerification;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import javax.sql.DataSource;
import java.util.UUID;

@Tag("postgres-concurrency")
class DuplicateReviewMigrationIntegrationTest {
    private DataSource server;
    private String prefix;

    @BeforeEach
    void ownedOnly() throws Exception {
        DuplicateReviewPostgresGuard.configuration();
        String url = System.getenv("DB_URL");
        server = new DriverManagerDataSource(url, "vl_donation01f", "");
        DuplicateReviewPostgresGuard.database(server);
        prefix = url.substring(0, url.lastIndexOf('/') + 1);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void upgradePreservesAllLegacyFieldsWithoutInferringAnyReview(boolean fresh) throws Exception {
        DataSource target = database();
        old(target, fresh);
        var j = new JdbcTemplate(target);
        seed(j);
        String oldFields = "select id,created_at,updated_at,source_member_id,duplicate_member_id,reviewer_id,"
                + "confidence_score,note,status from duplicate_suggestions order by id";
        var before = j.queryForList(oldFields);
        upgrade(target, fresh);
        assertThat(j.queryForList(oldFields)).isEqualTo(before);
        assertThat(j.queryForObject("select count(*) from duplicate_suggestions where record_origin='LEGACY_UNRECONCILED' "
                + "and family_tree_id is null and context_key is null and reviewed_at is null and version=0", Long.class))
                .isEqualTo(4);
        assertThat(j.queryForObject("select count(*) from flyway_schema_history", Long.class)).isEqualTo(fresh ? Long.parseLong(FreshPostgresUpgradeStrategy.TARGET) : 11);
        assertThat(j.queryForObject("select count(*) from pg_constraint where conrelid='duplicate_suggestions'::regclass "
                + "and conname in ('uk_duplicate_review_pair','fk_duplicate_review_source_tree',"
                + "'fk_duplicate_review_candidate_tree','ck_duplicate_review_mvp') and convalidated", Long.class)).isEqualTo(4);
        Object after = DonationBackupVerification.databaseFingerprint(target);
        upgrade(target, fresh);
        assertThat(DonationBackupVerification.databaseFingerprint(target)).isEqualTo(after);
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    void migrationFailureRollsBackOnlyItsOwnMetadataAndConstraints(boolean fresh) throws Exception {
        DataSource target = database();
        old(target, fresh);
        var j = new JdbcTemplate(target);
        seed(j);
        j.execute("create index idx_duplicate_review_tree_status_id on users(id)");
        Object before = DonationBackupVerification.databaseFingerprint(target);
        assertThatThrownBy(() -> upgrade(target, fresh)).isInstanceOf(RuntimeException.class);
        assertThat(DonationBackupVerification.databaseFingerprint(target)).isEqualTo(before);
    }

    private DataSource database() {
        String name = "dupreview_" + UUID.randomUUID().toString().replace("-", "");
        new JdbcTemplate(server).execute("create database " + name);
        return new DriverManagerDataSource(prefix + name, "vl_donation01f", "");
    }

    private void old(DataSource source, boolean fresh) {
        configured(source, fresh, fresh ? "6" : "9").migrate();
    }

    private void upgrade(DataSource source, boolean fresh) {
        Flyway flyway = configured(source, fresh, fresh ? FreshPostgresUpgradeStrategy.TARGET : "11");
        if (fresh) {
            var env = new MockEnvironment();
            env.setActiveProfiles("postgres", "postgres-fresh-upgrade");
            new FreshPostgresUpgradeStrategy(env).migrate(flyway);
        } else {
            flyway.migrate();
        }
    }

    private Flyway configured(DataSource source, boolean fresh, String version) {
        return Flyway.configure().dataSource(source).locations(fresh
                ? new String[]{FreshPostgresMigrationStrategy.LOCATION, FreshPostgresUpgradeStrategy.UPGRADE_LOCATION}
                : new String[]{"classpath:db/migration"}).schemas("public").defaultSchema("public").target(version)
                .baselineOnMigrate(false).validateOnMigrate(true).cleanDisabled(true).outOfOrder(false).load();
    }

    private void seed(JdbcTemplate j) {
        j.execute("insert into users(id,created_at,updated_at,email,password_hash,status,email_verified,phone_verified) "
                + "values(900001,now(),now(),'synthetic-migration@example.test','unused','ACTIVE',false,false)");
        j.execute("insert into clans(id,created_at,updated_at,name,code,owner_id) "
                + "values(900001,now(),now(),'Synthetic','DUP-SCHEMA',900001)");
        j.execute("insert into family_trees(id,created_at,updated_at,clan_id,name) "
                + "values(900001,now(),now(),900001,'Synthetic one'),(900002,now(),now(),900001,'Synthetic two')");
        j.execute("insert into family_members(id,created_at,updated_at,family_tree_id,full_name) "
                + "values(900001,now(),now(),900001,'Synthetic one'),(900002,now(),now(),900002,'Synthetic two')");
        j.execute("insert into duplicate_suggestions(id,created_at,updated_at,source_member_id,duplicate_member_id,"
                + "reviewer_id,status,confidence_score,note) values"
                + "(900001,now(),now(),900001,900002,900001,'CONFIRMED',0.99,'Synthetic legacy private'),"
                + "(900002,now(),now(),900001,900002,null,'REJECTED',null,null),"
                + "(900003,now(),now(),900002,900001,null,'MERGED',null,'Synthetic reverse'),"
                + "(900004,now(),now(),900001,900001,null,null,null,'Synthetic self')");
    }
}

