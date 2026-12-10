package com.company.project.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@Tag("postgres-concurrency")
class MigrationLineagePostgresTest {
    private final JdbcTemplate admin = new JdbcTemplate(source("event_finance_native"));

    @Test
    void canonicalTeamHistoryUpgradesFromTwentyWithoutChangingAppliedRows() {
        upgrade("migration");
    }

    @Test
    void localSePayHistoryUpgradesFromTwentyWithoutRepairOrChangingAppliedRows() {
        upgrade("local-donation-migration");
    }

    @Test
    void bothFreshHistoriesConvergeToSameActiveSchema() {
        var canonical = database();
        var local = database();
        assertThat(flyway(canonical, "fresh-upgrades", "21").migrate().migrationsExecuted).isEqualTo(21);
        assertThat(flyway(local, "local-donation-fresh-upgrades", "22").migrate().migrationsExecuted).isEqualTo(22);
        assertThat(columns(canonical)).isEqualTo(columns(local));
    }

    @Test
    void budgetAppendUpgradesEachHistoryWithoutChangingAppliedMigrations() {
        verifyBudgetAppendMigration("migration", "34", "35");
        verifyBudgetAppendMigration("local-donation-migration", "34", "35");
        verifyBudgetAppendMigration("committee-local-migration", "34", "35");
        verifyBudgetAppendMigration("fresh-upgrades", "30", "31");
        verifyBudgetAppendMigration("local-donation-fresh-upgrades", "31", "32");
    }

    @Test
    void missingPlatformStatsTableIsAddedToExistingNonCanonicalHistories() {
        verifyPlatformStatsMigration("local-donation-migration", "37", "38");
        verifyPlatformStatsMigration("committee-local-migration", "37", "38");
        verifyPlatformStatsMigration("fresh-upgrades", "33", "34");
        verifyPlatformStatsMigration("local-donation-fresh-upgrades", "34", "35");
    }

    @Test
    void senderOptionalUpgradesEveryHistoryWithoutChangingAppliedRows() {
        verifyOptionalSenderMigration("migration", "38", "39");
        verifyOptionalSenderMigration("local-donation-migration", "38", "39");
        verifyOptionalSenderMigration("committee-local-migration", "38", "39");
        verifyOptionalSenderMigration("fresh-upgrades", "34", "35");
        verifyOptionalSenderMigration("local-donation-fresh-upgrades", "35", "36");
    }

    @Test
    void eventRecurrenceAndExcelUpgradesEveryHistoryWithoutChangingAppliedRows() {
        verifyRecurrenceAndExcelMigration("migration", "46", "47");
        verifyRecurrenceAndExcelMigration("local-donation-migration", "46", "47");
        verifyRecurrenceAndExcelMigration("committee-local-migration", "46", "47");
        verifyRecurrenceAndExcelMigration("fresh-upgrades", "42", "43");
        verifyRecurrenceAndExcelMigration("local-donation-fresh-upgrades", "43", "44");
    }

    private void verifyRecurrenceAndExcelMigration(String location, String previous, String target) {
        var source = database();
        flyway(source, location, previous).migrate();
        var before = history(source);
        var jdbc = new JdbcTemplate(source);
        assertThat(jdbc.queryForObject("select to_regclass('public.event_recurrence_series')::text", String.class)).isNull();
        assertThat(jdbc.queryForObject("select to_regclass('public.genealogy_excel_imports')::text", String.class)).isNull();
        assertThat(flyway(source, location, target).migrate().migrationsExecuted).isEqualTo(1);
        assertThat(history(source).subList(0, before.size())).isEqualTo(before);
        assertThat(jdbc.queryForObject("select to_regclass('public.event_recurrence_series')::text", String.class)).isNotNull();
        assertThat(jdbc.queryForObject("select to_regclass('public.genealogy_excel_imports')::text", String.class)).isNotNull();
        flyway(source, location, target).validate();
    }

    private void verifyOptionalSenderMigration(String location, String previous, String target) {
        var source = database();
        flyway(source, location, previous).migrate();
        var before = history(source);
        var jdbc = new JdbcTemplate(source);
        String nullable = "select is_nullable from information_schema.columns where table_schema='public' "
                + "and table_name='donation_sandbox_payments' and column_name='sender_account_number'";
        assertThat(jdbc.queryForObject(nullable, String.class)).isEqualTo("NO");
        assertThat(flyway(source, location, target).migrate().migrationsExecuted).isEqualTo(1);
        assertThat(history(source).subList(0, before.size())).isEqualTo(before);
        assertThat(jdbc.queryForObject(nullable, String.class)).isEqualTo("YES");
        assertThat(jdbc.queryForObject("select count(*) from pg_trigger where tgrelid="
                + "'public.donation_sandbox_payments'::regclass and tgname='trg_donation_sandbox_payment_guard'",
                Long.class)).isEqualTo(1);
        flyway(source, location, target).validate();
    }

    private void verifyPlatformStatsMigration(String location, String previous, String target) {
        var source = database();
        flyway(source, location, previous).migrate();
        var before = history(source);
        var jdbc = new JdbcTemplate(source);
        assertThat(jdbc.queryForObject("select to_regclass('public.platform_daily_stats')::text", String.class)).isNull();
        assertThat(flyway(source, location, target).migrate().migrationsExecuted).isEqualTo(1);
        assertThat(history(source).subList(0, before.size())).isEqualTo(before);
        jdbc.update("insert into public.platform_daily_stats (stat_date) values (current_date)");
        assertThat(jdbc.queryForObject("select total_users from public.platform_daily_stats", Long.class)).isZero();
        flyway(source, location, target).validate();
    }

    private void verifyBudgetAppendMigration(String location, String previous, String target) {
        var source = database();
        flyway(source, location, previous).migrate();
        var before = history(source);
        var jdbc = new JdbcTemplate(source);
        assertThat(jdbc.queryForObject("select to_regprocedure('vl_event_budget_append_audit()')::text",
                String.class)).isNull();
        assertThat(flyway(source, location, target).migrate().migrationsExecuted).isEqualTo(1);
        assertThat(history(source).subList(0, before.size())).isEqualTo(before);
        assertThat(jdbc.queryForObject("select tgdeferrable and tginitdeferred from pg_trigger "
                + "where tgrelid='event_budget_items'::regclass and tgname='trg_finance_budget_append_audit'",
                Boolean.class)).isTrue();
        flyway(source, location, target).validate();
    }

    @Test
    void differentExistingLineagesCannotBeSwitchedByChangingLocations() {
        var local = database();
        flyway(local, "local-donation-migration", "20").migrate();
        var rows = history(local);
        assertThatThrownBy(() -> flyway(local, "migration", "24").validate()).isInstanceOf(RuntimeException.class);
        assertThat(history(local)).isEqualTo(rows);
        var canonical = database();
        flyway(canonical, "migration", "20").migrate();
        rows = history(canonical);
        assertThatThrownBy(() -> flyway(canonical, "local-donation-migration", "24").validate()).isInstanceOf(RuntimeException.class);
        assertThat(history(canonical)).isEqualTo(rows);
    }

    private void upgrade(String location) {
        var source = database();
        flyway(source, location, "20").migrate();
        var before = history(source);
        var jdbc = new JdbcTemplate(source);
        jdbc.execute("create table merge_preservation_probe (id integer primary key, marker varchar(40) not null)");
        jdbc.update("insert into merge_preservation_probe values (1,'preserve-original-data')");
        assertThat(flyway(source, location, "25").migrate().migrationsExecuted).isEqualTo(5);
        assertThat(history(source).subList(0, 20)).isEqualTo(before);
        assertThat(jdbc.queryForObject("select marker from merge_preservation_probe where id=1", String.class))
                .isEqualTo("preserve-original-data");
        assertThat(jdbc.queryForObject("select count(*) from information_schema.tables where table_schema='public' "
                + "and table_name in ('tree_navigation_links','donation_sandbox_refunds','event_finance_plans')", Long.class)).isEqualTo(3);
        flyway(source, location, "25").validate();
    }

    private DriverManagerDataSource database() {
        assertThat(admin.queryForObject("select current_user", String.class)).isEqualTo("sepay_test");
        assertThat(admin.queryForObject("select current_setting('server_version_num')::integer", Integer.class)).isBetween(160000,169999);
        assertThat(admin.queryForObject("select current_setting('port')", String.class)).isEqualTo("15458");
        String name = "merge_" + UUID.randomUUID().toString().replace("-", "");
        admin.execute("create database " + name);
        return source(name);
    }

    private DriverManagerDataSource source(String name) {
        return new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:15458/" + name, "sepay_test", "");
    }

    private Flyway flyway(DriverManagerDataSource source, String location, String target) {
        var config = Flyway.configure().dataSource(source).schemas("public").defaultSchema("public")
                .baselineOnMigrate(false).cleanDisabled(true).validateOnMigrate(true).outOfOrder(false).target(target);
        return (location.contains("fresh")
                ? config.locations("classpath:db/fresh-baseline", "classpath:db/" + location)
                : config.locations("classpath:db/" + location)).load();
    }

    private List<Map<String, Object>> history(DriverManagerDataSource source) {
        return new JdbcTemplate(source).queryForList("select version,script,checksum,success from flyway_schema_history order by installed_rank");
    }

    private List<String> columns(DriverManagerDataSource source) {
        return new JdbcTemplate(source).queryForList("select table_name || '.' || column_name || ':' || data_type || ':' || is_nullable "
                + "from information_schema.columns where table_schema='public' and table_name not in ('flyway_schema_history', 'genealogy_link_invitations') "
                + "order by table_name,column_name", String.class);
    }
}
