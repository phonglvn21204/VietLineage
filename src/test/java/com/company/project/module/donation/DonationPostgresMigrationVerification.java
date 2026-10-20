package com.company.project.module.donation;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.postgresql.util.PSQLException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Opt-in destructive fixture gate: only new donation01b_* databases on the isolated port. */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class DonationPostgresMigrationVerification {
    private String url;
    private String user;
    private String password;
    private String legacyFingerprint;
    private String legacySequence;
    private String v1Checksum;

    @BeforeAll
    void upgradeFreshV1WithLegacyFixture() throws Exception {
        url = System.getenv().getOrDefault("DB_URL", "");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15438/donation01b_rehearsal$");
        user = System.getenv("DB_USER");
        password = System.getenv("DB_PASS");
        try (Connection connection = connect(url)) {
            emptyPostgres16(connection);
            assertThat(flyway(url, "1").migrate().migrationsExecuted).isEqualTo(1);
            execute(connection, Files.readString(Path.of("src/test/resources/donation/v1-fixture.sql")));
            legacyFingerprint = legacy(connection);
            legacySequence = text(connection, "select last_value::text || ':' || is_called::text from donations_id_seq");
            v1Checksum = text(connection, "select checksum::text from flyway_schema_history where version='1'");
            assertThat(flyway(url, null).migrate().migrationsExecuted).isEqualTo(1);
            assertLegacy(connection);
            assertThat(text(connection, "select last_value::text || ':' || is_called::text from donations_id_seq"))
                    .isEqualTo(legacySequence);
            execute(connection, "insert into fund_account_identities(id,created_at,updated_at,bank_source,account_number) "
                    + "values(9100001,now(),now(),'FAKE-SOURCE','0000123')");
            execute(connection, "insert into fund_accounts(id,created_at,updated_at,clan_id,identity_id,created_by_id) "
                    + "values(9100001,now(),now(),9100001,9100001,9100001)");
            execute(connection, "insert into fund_account_versions(id,created_at,updated_at,fund_account_id,clan_id,"
                    + "config_version,holder_name,recorded_by_id) values "
                    + "(9100001,now(),now(),9100001,9100001,0,'Synthetic holder',9100001),"
                    + "(9100002,now(),now(),9100001,9100001,1,'Synthetic changed holder',9100001)");
            execute(connection, "insert into donation_campaigns(id,created_at,updated_at,clan_id,event_id,"
                    + "fund_account_version_id,name) values(9100001,now(),now(),9100001,9100001,9100001,'Synthetic draft')");
            execute(connection, "insert into donations(id,created_at,updated_at,clan_id,donor_id,amount,currency,status,"
                    + "record_origin,campaign_id,fund_account_version_id,confirmed_amount,refunded_amount,"
                    + "reserved_refund_amount,allocated_amount) values(9100100,now(),now(),9100001,9100001,100,'VND',"
                    + "'PENDING','MVP_RECORDED',9100001,9100001,0,0,0,0)");
            execute(connection, command("synthetic-key", "CREATE_DONATION", "'" + "a".repeat(64) + "'"));
        }
    }

    @Test
    void migrationHistoryAndNamedConstraintsAreValidatedAndReplayIsNoOp() throws Exception {
        Flyway flyway = flyway(url, null);
        flyway.validate();
        assertThat(flyway.migrate().migrationsExecuted).isZero();
        try (Connection connection = connect(url)) {
            assertLegacy(connection);
            assertThat(number(connection, "select count(*) from flyway_schema_history where success")).isEqualTo(2);
            assertThat(number(connection, "select count(*) from information_schema.tables where table_schema='public' "
                    + "and table_name <> 'flyway_schema_history'")).isEqualTo(57);
            assertThat(number(connection, "select count(*) from pg_constraint where conname in "
                    + "('uk_fund_account_identity','uk_fund_account_version','uk_donation_command',"
                    + "'fk_fund_version_account_scope','fk_campaign_event_scope','fk_campaign_fund_scope',"
                    + "'fk_donation_campaign_scope','ck_donations_mvp_amounts','ck_donation_campaign_audit') "
                    + "and convalidated")).isEqualTo(9);
            assertThat(number(connection, "select count(*) from pg_constraint where not convalidated")).isZero();
            assertThat(number(connection, "select count(*) from pg_constraint where contype='f' and confdeltype='c' "
                    + "and conrelid in ('donations'::regclass,'donation_campaigns'::regclass,'fund_accounts'::regclass,"
                    + "'fund_account_versions'::regclass,'donation_commands'::regclass)")).isZero();
            assertThat(number(connection, "select count(*) from pg_trigger where not tgisinternal "
                    + "and tgname like 'trg_%' and tgname in ('trg_fund_identity_immutable','trg_fund_version_immutable',"
                    + "'trg_donation_command_immutable','trg_fund_account_scope','trg_donation_campaign_guard',"
                    + "'trg_donation_record_guard')")).isEqualTo(6);
        }
    }

    @Test
    void partialThenFullRefundProjectionsAreExactButDoNotClaimBankProof() throws Exception {
        try (Connection connection = connect(url)) {
            connection.setAutoCommit(false);
            try {
                execute(connection, "update donations set status='SUCCESS',confirmed_amount=100,refunded_amount=25,"
                        + "reserved_refund_amount=30,allocated_amount=45,version=version+1 where id=9100100");
                assertThat(text(connection, "select (confirmed_amount-refunded_amount)::text from donations where id=9100100"))
                        .isEqualTo("75");
                execute(connection, "update donations set status='REFUNDED',refunded_amount=100,reserved_refund_amount=0,"
                        + "allocated_amount=0,version=version+1 where id=9100100");
                assertThat(number(connection, "select version from donations where id=9100100")).isEqualTo(2);
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void campaignOpensClosesCancelsWithAuditAndNoReopen() throws Exception {
        try (Connection connection = connect(url)) {
            connection.setAutoCommit(false);
            try {
                execute(connection, "update donation_campaigns set status='OPEN',opens_at='2026-10-11',"
                        + "opened_at=now(),opened_by_id=9100001,purpose='Synthetic purpose',"
                        + "cancellation_rules='Refund requested',support_contact='Synthetic contact' where id=9100001");
                execute(connection, "update donation_campaigns set status='CLOSED',closed_at=now(),closed_by_id=9100001 where id=9100001");
                execute(connection, "update donation_campaigns set status='CANCELLED',cancelled_at=now(),"
                        + "cancelled_by_id=9100001,cancel_reason='Synthetic cancellation' where id=9100001");
                assertThat(text(connection, "select status from donation_campaigns where id=9100001")).isEqualTo("CANCELLED");
                PSQLException error = assertThrows(PSQLException.class, () ->
                        execute(connection, "update donation_campaigns set status='OPEN' where id=9100001"));
                assertThat(error.getServerErrorMessage().getConstraint()).isEqualTo("ck_campaign_transition");
            } finally {
                connection.rollback();
            }
        }
    }

    @Test
    void baselineOneDatabaseUpgradesWithoutReplayingV1() throws Exception {
        String baselineUrl = url.replace("donation01b_rehearsal", "donation01b_baseline");
        try (Connection connection = connect(baselineUrl)) {
            emptyPostgres16(connection);
            execute(connection, Files.readString(Path.of("src/main/resources/db/migration/V1__baseline.sql")));
            execute(connection, "set search_path to public");
            execute(connection, Files.readString(Path.of("src/test/resources/donation/v1-fixture.sql")));
            String before = legacy(connection);
            Flyway flyway = flyway(baselineUrl, null);
            flyway.baseline();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
            flyway.validate();
            assertThat(legacy(connection)).isEqualTo(before);
            assertThat(number(connection, "select count(*) from flyway_schema_history where version='1' and type='BASELINE'"))
                    .isEqualTo(1);
            assertThat(number(connection, "select count(*) from flyway_schema_history where version='2' and success"))
                    .isEqualTo(1);
        }
    }

    @Test
    void incompatibleSchemaFailsAtomicallyInsteadOfPartiallyApplyingV2() throws Exception {
        String rollbackUrl = url.replace("donation01b_rehearsal", "donation01b_rollback");
        try (Connection connection = connect(rollbackUrl)) {
            emptyPostgres16(connection);
            assertThat(flyway(rollbackUrl, "1").migrate().migrationsExecuted).isEqualTo(1);
            execute(connection, Files.readString(Path.of("src/test/resources/donation/v1-fixture.sql")));
            String before = legacy(connection);
            execute(connection, "alter table donations add column record_origin text");
            assertThrows(FlywayException.class, () -> flyway(rollbackUrl, null).migrate());
            assertThat(legacy(connection)).isEqualTo(before);
            assertThat(number(connection, "select count(*) from information_schema.tables where table_schema='public' "
                    + "and table_name in ('fund_accounts','fund_account_versions','fund_account_identities','donation_campaigns','donation_commands')"))
                    .isZero();
            assertThat(number(connection, "select count(*) from flyway_schema_history where version='2'")).isZero();
            assertThat(number(connection, "select count(*) from pg_constraint where conname='uk_events_clan_scope'")).isZero();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("constraintCases")
    void directSqlCannotBypassFoundationConstraints(SqlCase test) throws Exception {
        try (Connection connection = connect(url)) {
            connection.setAutoCommit(false);
            try {
                if (test.setup() != null) {
                    execute(connection, test.setup());
                }
                PSQLException error = assertThrows(PSQLException.class, () -> execute(connection, test.sql()));
                assertThat(error.getSQLState()).isEqualTo(test.state());
                assertThat(error.getServerErrorMessage().getConstraint()).isEqualTo(test.constraint());
            } finally {
                connection.rollback();
            }
        }
    }

    private static Stream<SqlCase> constraintCases() {
        String money = "ck_donations_mvp_amounts";
        String campaign = "update donation_campaigns set ";
        String opened = campaign + "status='OPEN',opens_at='2026-10-11',opened_at=now(),opened_by_id=9100001,"
                + "purpose='Synthetic purpose',cancellation_rules='Refund requested',support_contact='Synthetic contact' where id=9100001";
        return Stream.of(
                check("fraction below scale", claim("1.001", "0", "0", "0", "0", "PENDING"), money),
                check("zero declared", claim("0", "0", "0", "0", "0", "PENDING"), money),
                check("over cap", claim("1000000000000", "0", "0", "0", "0", "PENDING"), money),
                check("negative confirmed", claim("100", "-1", "0", "0", "0", "PENDING"), money),
                check("null projection", claim("100", "null", "0", "0", "0", "PENDING"), money),
                check("fraction confirmed", claim("100", "1.001", "0", "0", "0", "SUCCESS"), money),
                check("negative refund", claim("100", "100", "-1", "0", "0", "SUCCESS"), money),
                check("fraction refund", claim("100", "100", "1.001", "0", "0", "SUCCESS"), money),
                check("fraction reservation", claim("100", "100", "0", "1.001", "0", "SUCCESS"), money),
                check("fraction allocation", claim("100", "100", "0", "0", "1.001", "SUCCESS"), money),
                check("overlapping commitments", claim("100", "100", "25", "30", "46", "SUCCESS"), money),
                check("pending with receipt", claim("100", "100", "0", "0", "0", "PENDING"), money),
                check("false full refund", claim("100", "100", "99", "0", "0", "REFUNDED"), money),
                check("missing status", "update donations set status=null where id=9100100", money),
                check("non VND", "update donations set currency='USD' where id=9100100", money),
                check("legacy laundering", "update donations set record_origin='MVP_RECORDED' where id=9100001", "ck_donation_record_immutable"),
                check("immutable declared", "update donations set amount=200 where id=9100100", "ck_donation_record_immutable"),
                check("version bound", "update donations set version=-1 where id=9100100", "ck_donations_version"),
                check("open incomplete", campaign + "status='OPEN',opened_at=now(),opened_by_id=9100001 where id=9100001", "ck_donation_campaign_open"),
                check("open without audit", campaign + "status='OPEN',opens_at=now(),purpose='p',cancellation_rules='r',support_contact='c' where id=9100001", "ck_donation_campaign_audit"),
                check("target fraction", campaign + "target_amount=1.001 where id=9100001", "ck_donation_campaign"),
                check("target NaN", campaign + "target_amount='NaN'::numeric where id=9100001", "ck_donation_campaign"),
                check("target infinity", campaign + "target_amount='Infinity'::numeric where id=9100001", "ck_donation_campaign"),
                check("invalid window", campaign + "opens_at=now(),closes_at=now() where id=9100001", "ck_donation_campaign"),
                check("skip close", campaign + "status='CLOSED',opened_at=now(),opened_by_id=9100001,closed_at=now(),closed_by_id=9100001 where id=9100001", "ck_campaign_transition"),
                new SqlCase("freeze purpose after open", opened, campaign + "purpose='Changed' where id=9100001", "23514", "ck_campaign_frozen_terms"),
                new SqlCase("freeze snapshot after open", opened, campaign + "fund_account_version_id=9100002 where id=9100001", "23514", "ck_campaign_frozen_terms"),
                fk("cross clan event", campaign + "event_id=9100002 where id=9100001", "fk_campaign_event_scope"),
                fk("cross clan snapshot", "insert into donation_campaigns(created_at,updated_at,clan_id,fund_account_version_id,name) "
                        + "values(now(),now(),9100002,9100001,'Synthetic')", "fk_campaign_fund_scope"),
                fk("cross clan fund version", "insert into fund_account_versions(created_at,updated_at,fund_account_id,clan_id,config_version,holder_name,recorded_by_id) "
                        + "values(now(),now(),9100001,9100002,2,'Synthetic',9100001)", "fk_fund_version_account_scope"),
                fk("wrong campaign snapshot", "insert into donations(created_at,updated_at,clan_id,donor_id,amount,currency,status,record_origin,"
                        + "campaign_id,fund_account_version_id,confirmed_amount,refunded_amount,reserved_refund_amount,allocated_amount) "
                        + "values(now(),now(),9100001,9100001,100,'VND','PENDING','MVP_RECORDED',9100001,9100002,0,0,0,0)", "fk_donation_campaign_scope"),
                unique("account identity", "insert into fund_account_identities(created_at,updated_at,bank_source,account_number) values(now(),now(),'FAKE-SOURCE','0000123')", "uk_fund_account_identity"),
                unique("account version", "insert into fund_account_versions(created_at,updated_at,fund_account_id,clan_id,config_version,holder_name,recorded_by_id) "
                        + "values(now(),now(),9100001,9100001,0,'Synthetic',9100001)", "uk_fund_account_version"),
                unique("same idempotency", command("synthetic-key", "CREATE_DONATION", "'" + "b".repeat(64) + "'"), "uk_donation_command"),
                check("incomplete digest", command("another-key", "CREATE_DONATION", "'short'"), "ck_donation_command"),
                check("immutable identity", "update fund_account_identities set account_number='999' where id=9100001", "ck_donation_append_only"),
                check("immutable snapshot", "update fund_account_versions set holder_name='Changed' where id=9100001", "ck_donation_append_only"),
                check("immutable command", "delete from donation_commands", "ck_donation_append_only"),
                check("immutable fund scope", "update fund_accounts set clan_id=9100002 where id=9100001", "ck_fund_account_scope_immutable"),
                fk("campaign dependency", "delete from donation_campaigns where id=9100001", "fk_donation_campaign"),
                fk("applied command dependency", "delete from donations where id=9100100", "fk_donation_command_donation")
        );
    }

    private static String claim(String amount, String confirmed, String refunded, String reserved, String allocated, String status) {
        return "insert into donations(created_at,updated_at,clan_id,donor_id,amount,currency,status,record_origin,"
                + "campaign_id,fund_account_version_id,confirmed_amount,refunded_amount,reserved_refund_amount,allocated_amount) "
                + "values(now(),now(),9100001,9100001," + amount + ",'VND','" + status + "','MVP_RECORDED',9100001,9100001,"
                + confirmed + "," + refunded + "," + reserved + "," + allocated + ")";
    }

    private static String command(String key, String operation, String digest) {
        return "insert into donation_commands(created_at,updated_at,principal_id,operation,idempotency_key,request_digest,donation_id,result_version) "
                + "values(now(),now(),9100001,'" + operation + "','" + key + "'," + digest + ",9100100,0)";
    }

    private static SqlCase check(String name, String sql, String constraint) {
        return new SqlCase(name, null, sql, "23514", constraint);
    }

    private static SqlCase fk(String name, String sql, String constraint) {
        return new SqlCase(name, null, sql, "23503", constraint);
    }

    private static SqlCase unique(String name, String sql, String constraint) {
        return new SqlCase(name, null, sql, "23505", constraint);
    }

    private void assertLegacy(Connection connection) throws Exception {
        assertThat(legacy(connection)).isEqualTo(legacyFingerprint);
        assertThat(text(connection, "select checksum::text from flyway_schema_history where version='1'"))
                .isEqualTo(v1Checksum);
        assertThat(number(connection, "select count(*) from donations where id between 9100001 and 9100004 "
                + "and record_origin='LEGACY_UNRECONCILED' and version=0 and confirmed_amount is null "
                + "and refunded_amount is null and reserved_refund_amount is null and allocated_amount is null "
                + "and campaign_id is null and fund_account_version_id is null")).isEqualTo(4);
    }

    private static String legacy(Connection connection) throws Exception {
        return text(connection, "select md5(string_agg(row(id,created_at,updated_at,amount,currency,donated_at,message,"
                + "status,clan_id,donor_id,event_id)::text,'|' order by id)) from donations where id between 9100001 and 9100004");
    }

    private Flyway flyway(String jdbcUrl, String target) {
        var config = Flyway.configure().dataSource(jdbcUrl, user, password);
        if (target != null) {
            config.target(target);
        }
        return config.load();
    }

    private Connection connect(String jdbcUrl) throws Exception {
        return DriverManager.getConnection(jdbcUrl, user, password);
    }

    private void emptyPostgres16(Connection connection) throws Exception {
        assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
        assertThat(connection.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
        assertThat(number(connection, "select count(*) from information_schema.tables where table_schema='public'")).isZero();
    }

    private static void execute(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement()) {
            statement.execute(sql);
        }
    }

    private static long number(Connection connection, String sql) throws Exception {
        return Long.parseLong(text(connection, sql));
    }

    private static String text(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getString(1);
        }
    }

    private record SqlCase(String name, String setup, String sql, String state, String constraint) {
        @Override
        public String toString() {
            return name;
        }
    }
}
