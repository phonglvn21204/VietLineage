package com.company.project.common.config;

import java.io.InputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.Configuration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;
import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class FreshPostgresUpgradeStrategyTest {
    private final Flyway flyway = mock(Flyway.class);
    private final Configuration config = mock(Configuration.class);
    private final DataSource source = mock(DataSource.class);
    private final MockEnvironment environment = new MockEnvironment();
    private ResultSet historyRows;

    @BeforeEach
    void fixture() {
        environment.setActiveProfiles("postgres", "postgres-fresh-upgrade");
        when(flyway.getConfiguration()).thenReturn(config);
        when(config.getLocations()).thenReturn(new Location[]{new Location(FreshPostgresMigrationStrategy.LOCATION),
                new Location(FreshPostgresUpgradeStrategy.UPGRADE_LOCATION)});
        when(config.getTarget()).thenReturn(MigrationVersion.fromVersion(FreshPostgresUpgradeStrategy.TARGET));
        when(config.getSchemas()).thenReturn(new String[]{"public"});
        when(config.getDefaultSchema()).thenReturn("public");
        when(config.getTable()).thenReturn("flyway_schema_history");
        when(config.isValidateOnMigrate()).thenReturn(true);
        when(config.isCleanDisabled()).thenReturn(true);
        when(config.getDataSource()).thenReturn(source);
    }

    @ParameterizedTest
    @ValueSource(strings = {"no-postgres", "no-opt-in", "both-fresh", "location", "schema", "default-schema", "table", "target", "baseline", "clean", "validate", "out-of-order"})
    void rejectsUnsafeConfigurationBeforeConnection(String option) throws Exception {
        switch (option) {
            case "no-postgres" -> environment.setActiveProfiles("postgres-fresh-upgrade");
            case "no-opt-in" -> environment.setActiveProfiles("postgres");
            case "both-fresh" -> environment.setActiveProfiles("postgres", "postgres-fresh", "postgres-fresh-upgrade");
            case "location" -> when(config.getLocations()).thenReturn(new Location[]{new Location("classpath:db/migration")});
            case "schema" -> when(config.getSchemas()).thenReturn(new String[]{"other"});
            case "default-schema" -> when(config.getDefaultSchema()).thenReturn("other");
            case "table" -> when(config.getTable()).thenReturn("other_history");
            case "target" -> when(config.getTarget()).thenReturn(MigrationVersion.LATEST);
            case "baseline" -> when(config.isBaselineOnMigrate()).thenReturn(true);
            case "clean" -> when(config.isCleanDisabled()).thenReturn(false);
            case "validate" -> when(config.isValidateOnMigrate()).thenReturn(false);
            case "out-of-order" -> when(config.isOutOfOrder()).thenReturn(true);
            default -> throw new AssertionError("Unknown case");
        }
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class);
        verify(source, never()).getConnection();
        verify(flyway, never()).migrate();
    }

    @ParameterizedTest
    @ValueSource(ints = {15, 17})
    void onlyPostgres16Accepted(int major) throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(major);
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class);
        verify(flyway, never()).migrate();
    }

    @Test
    void emptyTargetMayMigrateButDriverErrorCannotLeak() throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        ResultSet rows = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(16);
        when(c.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getLong(1)).thenReturn(0L);
        strategy().migrate(flyway);
        verify(flyway).migrate();
        when(source.getConnection()).thenThrow(new SQLException("SYNTHETIC-SENSITIVE-URL"));
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessage("Unable to verify the fresh PostgreSQL upgrade target").hasNoCause();
    }

    @Test
    void nonPostgresDatabaseCannotPassVersionCheck() throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("H2");
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("PostgreSQL 16");
        verify(flyway, never()).migrate();
    }

    @Test
    void missingCatalogCountRowRejectsUnknownTarget() throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        ResultSet rows = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(16);
        when(c.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);
        when(rows.next()).thenReturn(false);
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("different migration lineage");
        verify(flyway, never()).migrate();
    }

    @Test
    void existingUserObjectsRejectFreshUpgrade() throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        ResultSet rows = mock(ResultSet.class);
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(16);
        when(c.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(rows);
        when(rows.next()).thenReturn(true);
        when(rows.getLong(1)).thenReturn(0L, 1L, 0L, 0L, 0L);
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("different migration lineage");
        verify(flyway, never()).migrate();
    }

    @ParameterizedTest
    @ValueSource(strings = {"version", "type", "success"})
    void malformedHistoryRowCannotPassUpgradeGuard(String field) throws Exception {
        history(1, false);
        switch (field) {
            case "version" -> when(historyRows.getString(1)).thenReturn("2");
            case "type" -> when(historyRows.getString(2)).thenReturn("BASELINE");
            case "success" -> when(historyRows.getBoolean(4)).thenReturn(false);
            default -> throw new AssertionError(field);
        }
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("different migration lineage");
        verify(flyway, never()).migrate();
    }

    @Test
    void allIncrementalPayloadsAreByteIdentical() throws Exception {
        for (String[] pair : new String[][]{
                {"V19__clan_committee_terms_and_memberships.sql", "V16__clan_committee_terms_and_memberships.sql"},
                {"V21__donation_sepay_bank_hub.sql", "V17__donation_sepay_bank_hub.sql"},
                {"V22__donation_sandbox_refunds.sql", "V18__donation_sandbox_refunds.sql"},
                {"V23__event_finance.sql", "V19__event_finance.sql"}}) {
            try (var legacy = new ClassPathResource("db/migration/" + pair[0]).getInputStream();
                    var fresh = new ClassPathResource("db/fresh-upgrades/" + pair[1]).getInputStream()) {
                assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
            }
        }
        try (var legacy = new ClassPathResource("db/migration/V20__subscription_period_cancellation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V15__subscription_period_cancellation.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V18__tree_navigation_links.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V14__tree_navigation_links.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V16__cross_clan_links.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V13__cross_clan_links.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V15__clan_relationships.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V12__clan_relationships.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V14__restoration_workflow.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V11__restoration_workflow.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V13__platform_subscription_admin.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V10__platform_subscription_admin.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V5__clan_website_foundation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V2__clan_website_foundation.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V6__clan_website_posts.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V3__clan_website_posts.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V7__clan_website_sharing.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V4__clan_website_sharing.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V8__report_foundation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V5__report_foundation.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V9__report_quota_foundation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V6__report_quota_foundation.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V10__duplicate_review_workflow.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V7__duplicate_review_workflow.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V11__clan_role_codes.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V8__clan_role_codes.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
        try (var legacy = new ClassPathResource("db/migration/V12__subscription_foundation.sql").getInputStream();
                var fresh = new ClassPathResource("db/fresh-upgrades/V9__subscription_foundation.sql").getInputStream()) {
            assertThat(canonicalSql(legacy)).isEqualTo(canonicalSql(fresh));
        }
    }

    private String canonicalSql(InputStream stream) throws IOException {
        return new String(stream.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private FreshPostgresUpgradeStrategy strategy() {
        return new FreshPostgresUpgradeStrategy(environment);
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45})
    void onlyExactOrderedFreshPrefixesThroughCurrentTargetAreAccepted(int prefix) throws Exception {
        history(prefix, false);
        strategy().migrate(flyway);
        verify(flyway).migrate();
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29})
    void emptyUnknownOrExtraHistoryCannotBroadenTheGuard(int prefix) throws Exception {
        history(prefix, true);
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class);
        verify(flyway, never()).migrate();
    }

    @ParameterizedTest
    @ValueSource(ints = {1, 13, 14, 15, 16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 32, 33, 34, 35, 36, 37, 38, 39, 40, 41, 42, 43, 44, 45, 46})
    void localHistoryRequiresExplicitProfileAndExactPrefixes(int prefix) throws Exception {
        environment.setActiveProfiles("postgres", "postgres-fresh-upgrade", FreshPostgresUpgradeStrategy.LOCAL_PROFILE);
        when(config.getLocations()).thenReturn(new Location[]{new Location(FreshPostgresMigrationStrategy.LOCATION),
                new Location(FreshPostgresUpgradeStrategy.LOCAL_UPGRADE_LOCATION)});
        when(config.getTarget()).thenReturn(MigrationVersion.fromVersion(FreshPostgresUpgradeStrategy.LOCAL_TARGET));
        history(prefix, false);
        strategy().migrate(flyway);
        verify(flyway).migrate();
    }

    @Test
    void localHistoryCannotBeSelectedWithCanonicalProfileSettings() throws Exception {
        environment.setActiveProfiles("postgres", "postgres-fresh-upgrade", FreshPostgresUpgradeStrategy.LOCAL_PROFILE);
        assertThatThrownBy(() -> strategy().migrate(flyway)).isInstanceOf(IllegalStateException.class);
        verify(source, never()).getConnection();
        verify(flyway, never()).migrate();
    }

    private void history(int prefix, boolean corrupt) throws Exception {
        Connection c = mock(Connection.class);
        DatabaseMetaData metadata = mock(DatabaseMetaData.class);
        Statement statement = mock(Statement.class);
        ResultSet existence = mock(ResultSet.class);
        ResultSet rows = mock(ResultSet.class);
        historyRows = rows;
        when(source.getConnection()).thenReturn(c);
        when(c.getMetaData()).thenReturn(metadata);
        when(metadata.getDatabaseProductName()).thenReturn("PostgreSQL");
        when(metadata.getDatabaseMajorVersion()).thenReturn(16);
        when(c.createStatement()).thenReturn(statement);
        when(statement.executeQuery(anyString())).thenReturn(existence, rows);
        when(existence.next()).thenReturn(true);
        when(existence.getLong(1)).thenReturn(1L);
        String[] scripts = {FreshPostgresMigrationStrategy.SCRIPT, FreshPostgresUpgradeStrategy.SCRIPT,
            FreshPostgresUpgradeStrategy.POST_SCRIPT, FreshPostgresUpgradeStrategy.SHARING_SCRIPT,
            FreshPostgresUpgradeStrategy.REPORT_SCRIPT, FreshPostgresUpgradeStrategy.REPORT_QUOTA_SCRIPT,
            FreshPostgresUpgradeStrategy.DUPLICATE_REVIEW_SCRIPT, FreshPostgresUpgradeStrategy.CLAN_ROLE_SCRIPT,
            FreshPostgresUpgradeStrategy.SUBSCRIPTION_SCRIPT, FreshPostgresUpgradeStrategy.ADMIN_SCRIPT,
            FreshPostgresUpgradeStrategy.RESTORATION_SCRIPT, FreshPostgresUpgradeStrategy.CLAN_RELATIONSHIP_SCRIPT,
            FreshPostgresUpgradeStrategy.CROSS_CLAN_LINK_SCRIPT, FreshPostgresUpgradeStrategy.TREE_NAVIGATION_SCRIPT,
            FreshPostgresUpgradeStrategy.SUBSCRIPTION_CANCELLATION_SCRIPT,
            FreshPostgresUpgradeStrategy.COMMITTEE_SCRIPT, FreshPostgresUpgradeStrategy.DONATION_BANK_HUB_SCRIPT,
            FreshPostgresUpgradeStrategy.SANDBOX_REFUND_SCRIPT, FreshPostgresUpgradeStrategy.EVENT_FINANCE_SCRIPT,
            FreshPostgresUpgradeStrategy.SANDBOX_PAYMENT_SCRIPT, FreshPostgresUpgradeStrategy.RESPONSIBILITY_SCRIPT,
            FreshPostgresUpgradeStrategy.COMMITTEE_LIFECYCLE_SCRIPT, FreshPostgresUpgradeStrategy.SUBSCRIPTION_SEPAY_SCRIPT, FreshPostgresUpgradeStrategy.THEME_SCRIPT, FreshPostgresUpgradeStrategy.PROFILE_SHARE_SCRIPT,
            FreshPostgresUpgradeStrategy.SELECTION_SCRIPT, FreshPostgresUpgradeStrategy.POST_MEDIA_SCRIPT,
            FreshPostgresUpgradeStrategy.REVIEW_SCRIPT, "V29__restoration_package_orders.sql",
            "V30__event_budget_and_collection_close.sql", "V31__event_budget_append_items.sql",
            "V32__expanded_kinship_terms.sql", "V33__donation_campaign_notices.sql",
            "V34__platform_daily_stats.sql", "V35__sandbox_payment_optional_sender.sql",
            "V36__standalone_restoration_quota.sql", "V37__single_clan_administrator.sql",
            "V38__refund_recipient_confirmation.sql", "V39__clan_heritage_profile.sql", "V40__family_branches.sql", "V41__clan_succession.sql", "V42__genealogy_imports.sql", "V43__branch_graph_scope_indexes.sql", "V44__event_recurrence_and_excel.sql", "V45__branch_media_albums.sql", "V46__branch_management_and_events.sql", "V47__relationship_historical_record.sql", "V48__inactivity_succession.sql", "V49__tree_presentations.sql"};
        if (Arrays.asList(environment.getActiveProfiles()).contains(FreshPostgresUpgradeStrategy.LOCAL_PROFILE)) {
            scripts = new String[]{FreshPostgresMigrationStrategy.SCRIPT, FreshPostgresUpgradeStrategy.SCRIPT,
                FreshPostgresUpgradeStrategy.POST_SCRIPT, FreshPostgresUpgradeStrategy.SHARING_SCRIPT,
                FreshPostgresUpgradeStrategy.REPORT_SCRIPT, FreshPostgresUpgradeStrategy.REPORT_QUOTA_SCRIPT,
                FreshPostgresUpgradeStrategy.DUPLICATE_REVIEW_SCRIPT, FreshPostgresUpgradeStrategy.CLAN_ROLE_SCRIPT,
                FreshPostgresUpgradeStrategy.SUBSCRIPTION_SCRIPT, FreshPostgresUpgradeStrategy.ADMIN_SCRIPT,
                FreshPostgresUpgradeStrategy.RESTORATION_SCRIPT, FreshPostgresUpgradeStrategy.CLAN_RELATIONSHIP_SCRIPT,
                FreshPostgresUpgradeStrategy.CROSS_CLAN_LINK_SCRIPT, "V14__genealogy_link_invitations.sql",
                "V15__donation_sepay_bank_hub.sql", "V16__donation_sandbox_refunds.sql", "V17__event_finance.sql",
                "V18__tree_navigation_links.sql", "V19__clan_committee_terms_and_memberships.sql",
                "V20__subscription_period_cancellation.sql", "V21__donation_sandbox_payments.sql",
                "V22__event_responsible_user.sql", "V23__committee_term_lifecycle.sql",
                "V24__subscription_sepay.sql", "V25__website_themes.sql", "V26__profile_shares.sql",
                "V27__website_selection.sql", "V28__website_post_media.sql",
                "V29__report_owner_manager_review.sql", "V30__restoration_package_orders.sql",
                "V31__event_budget_and_collection_close.sql", "V32__event_budget_append_items.sql",
                "V33__expanded_kinship_terms.sql", "V34__donation_campaign_notices.sql",
                "V35__platform_daily_stats.sql", "V36__sandbox_payment_optional_sender.sql",
                "V37__standalone_restoration_quota.sql", "V38__single_clan_administrator.sql",
                "V39__refund_recipient_confirmation.sql", "V40__clan_heritage_profile.sql", "V41__family_branches.sql", "V42__clan_succession.sql", "V43__genealogy_imports.sql", "V44__branch_graph_scope_indexes.sql", "V45__event_recurrence_and_excel.sql", "V46__branch_media_albums.sql", "V47__branch_management_and_events.sql", "V48__relationship_historical_record.sql", "V49__inactivity_succession.sql", "V50__tree_presentations.sql"};
        }
        final String[] expectedScripts = scripts;
        int[] position = {-1};
        when(rows.next()).thenAnswer(call -> ++position[0] < prefix);
        when(rows.getString(1)).thenAnswer(call -> Integer.toString(position[0] + 1));
        when(rows.getString(2)).thenReturn("SQL");
        when(rows.getBoolean(4)).thenReturn(true);
        when(rows.getString(3)).thenAnswer(call -> corrupt || position[0] >= expectedScripts.length ? "UNKNOWN.sql" : expectedScripts[position[0]]);
    }
}
