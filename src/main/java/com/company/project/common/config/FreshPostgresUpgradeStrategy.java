package com.company.project.common.config;

import lombok.RequiredArgsConstructor;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.Location;
import org.flywaydb.core.api.MigrationVersion;
import org.flywaydb.core.api.configuration.Configuration;
import org.springframework.boot.autoconfigure.flyway.FlywayMigrationStrategy;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

@Component
@Profile("postgres-fresh-upgrade")
@RequiredArgsConstructor
public class FreshPostgresUpgradeStrategy implements FlywayMigrationStrategy {
    public static final String UPGRADE_LOCATION = "classpath:db/fresh-upgrades";
    public static final String SCRIPT = "V2__clan_website_foundation.sql";
    public static final String POST_SCRIPT = "V3__clan_website_posts.sql";
    public static final String SHARING_SCRIPT = "V4__clan_website_sharing.sql";
    public static final String REPORT_SCRIPT = "V5__report_foundation.sql";
    public static final String REPORT_QUOTA_SCRIPT = "V6__report_quota_foundation.sql";
    public static final String DUPLICATE_REVIEW_SCRIPT = "V7__duplicate_review_workflow.sql";
    public static final String CLAN_ROLE_SCRIPT = "V8__clan_role_codes.sql";
    public static final String SUBSCRIPTION_SCRIPT = "V9__subscription_foundation.sql";
    public static final String ADMIN_SCRIPT = "V10__platform_subscription_admin.sql";
    public static final String RESTORATION_SCRIPT = "V11__restoration_workflow.sql";
    public static final String CLAN_RELATIONSHIP_SCRIPT = "V12__clan_relationships.sql";
    public static final String CROSS_CLAN_LINK_SCRIPT = "V13__cross_clan_links.sql";
    public static final String TREE_NAVIGATION_SCRIPT = "V14__tree_navigation_links.sql";
    public static final String SUBSCRIPTION_CANCELLATION_SCRIPT = "V15__subscription_period_cancellation.sql";
    public static final String COMMITTEE_SCRIPT = "V16__clan_committee_terms_and_memberships.sql";
    public static final String DONATION_BANK_HUB_SCRIPT = "V17__donation_sepay_bank_hub.sql";
    public static final String SANDBOX_REFUND_SCRIPT = "V18__donation_sandbox_refunds.sql";
    public static final String EVENT_FINANCE_SCRIPT = "V19__event_finance.sql";
    public static final String SANDBOX_PAYMENT_SCRIPT = "V20__donation_sandbox_payments.sql";
    public static final String RESPONSIBILITY_SCRIPT = "V21__event_responsible_user.sql";
    public static final String COMMITTEE_LIFECYCLE_SCRIPT = "V22__committee_term_lifecycle.sql";
    public static final String SUBSCRIPTION_SEPAY_SCRIPT = "V23__subscription_sepay.sql";
    public static final String THEME_SCRIPT = "V24__website_themes.sql";
    public static final String PROFILE_SHARE_SCRIPT = "V25__profile_shares.sql";
    public static final String SELECTION_SCRIPT = "V26__website_selection.sql";
    public static final String POST_MEDIA_SCRIPT = "V27__website_post_media.sql";
    public static final String REVIEW_SCRIPT = "V28__report_owner_manager_review.sql";
    public static final String TARGET = "49";
    public static final String LOCAL_PROFILE = "postgres-donation-local";
    public static final String LOCAL_UPGRADE_LOCATION = "classpath:db/local-donation-fresh-upgrades";
    public static final String LOCAL_TARGET = "50";
    private final Environment environment;

    @Override
    public void migrate(Flyway flyway) {
        Configuration config = flyway.getConfiguration();
        List<String> profiles = Arrays.asList(environment.getActiveProfiles());
        if (!profiles.contains("postgres") || !profiles.contains("postgres-fresh-upgrade") || profiles.contains("postgres-fresh")
                || !Arrays.equals(config.getLocations(), new Location[]{new Location(FreshPostgresMigrationStrategy.LOCATION),
                    new Location(localHistory() ? LOCAL_UPGRADE_LOCATION : UPGRADE_LOCATION)})
                || !"public".equals(config.getDefaultSchema()) || !Arrays.equals(config.getSchemas(), new String[]{"public"})
                || !MigrationVersion.fromVersion(localHistory() ? LOCAL_TARGET : TARGET).equals(config.getTarget())
                || !"flyway_schema_history".equals(config.getTable()) || config.isBaselineOnMigrate()
                || !config.isValidateOnMigrate() || !config.isCleanDisabled() || config.isOutOfOrder()) {
            throw new IllegalStateException("Fresh PostgreSQL upgrade requires its protected profile/settings");
        }
        try (Connection c = config.getDataSource().getConnection()) {
            c.setReadOnly(true);
            requireTarget(c);
        } catch (SQLException ex) {
            throw new IllegalStateException("Unable to verify the fresh PostgreSQL upgrade target");
        }
        flyway.migrate();
    }

    private void requireTarget(Connection c) throws SQLException {
        if (!"PostgreSQL".equals(c.getMetaData().getDatabaseProductName()) || c.getMetaData().getDatabaseMajorVersion() != 16) {
            throw new IllegalStateException("Fresh PostgreSQL upgrade requires PostgreSQL 16");
        }
        boolean history = count(c, "select count(*) from pg_catalog.pg_class r join pg_catalog.pg_namespace n on n.oid=r.relnamespace "
                + "where n.nspname='public' and r.relname='flyway_schema_history' and r.relkind='r'") == 1;
        if (history) {
            try (var statement = c.createStatement(); var rows = statement.executeQuery(
                    "select version,type,script,success from public.flyway_schema_history order by installed_rank")) {
                List<String> scripts = List.of(FreshPostgresMigrationStrategy.SCRIPT, SCRIPT, POST_SCRIPT, SHARING_SCRIPT,
                        REPORT_SCRIPT, REPORT_QUOTA_SCRIPT, DUPLICATE_REVIEW_SCRIPT, CLAN_ROLE_SCRIPT,
                        SUBSCRIPTION_SCRIPT, ADMIN_SCRIPT, RESTORATION_SCRIPT, CLAN_RELATIONSHIP_SCRIPT,
                        CROSS_CLAN_LINK_SCRIPT);
                List<String> orderedScripts = new ArrayList<>(scripts);
                if (localHistory()) {
                    orderedScripts.addAll(List.of("V14__genealogy_link_invitations.sql",
                            "V15__donation_sepay_bank_hub.sql", "V16__donation_sandbox_refunds.sql",
                            "V17__event_finance.sql", "V18__tree_navigation_links.sql",
                            "V19__clan_committee_terms_and_memberships.sql", "V20__subscription_period_cancellation.sql",
                            "V21__donation_sandbox_payments.sql", "V22__event_responsible_user.sql",
                            "V23__committee_term_lifecycle.sql", "V24__subscription_sepay.sql", "V25__website_themes.sql", "V26__profile_shares.sql",
                            "V27__website_selection.sql", "V28__website_post_media.sql",
                            "V29__report_owner_manager_review.sql", "V30__restoration_package_orders.sql",
                            "V31__event_budget_and_collection_close.sql", "V32__event_budget_append_items.sql",
                            "V33__expanded_kinship_terms.sql", "V34__donation_campaign_notices.sql",
                            "V35__platform_daily_stats.sql", "V36__sandbox_payment_optional_sender.sql",
                            "V37__standalone_restoration_quota.sql", "V38__single_clan_administrator.sql",
                            "V39__refund_recipient_confirmation.sql",
                            "V40__clan_heritage_profile.sql", "V41__family_branches.sql", "V42__clan_succession.sql", "V43__genealogy_imports.sql", "V44__branch_graph_scope_indexes.sql", "V45__event_recurrence_and_excel.sql", "V46__branch_media_albums.sql", "V47__branch_management_and_events.sql", "V48__relationship_historical_record.sql", "V49__inactivity_succession.sql", "V50__tree_presentations.sql"));
                } else {
                    orderedScripts.addAll(List.of(TREE_NAVIGATION_SCRIPT, SUBSCRIPTION_CANCELLATION_SCRIPT,
                            COMMITTEE_SCRIPT, DONATION_BANK_HUB_SCRIPT, SANDBOX_REFUND_SCRIPT,
                            EVENT_FINANCE_SCRIPT, SANDBOX_PAYMENT_SCRIPT, RESPONSIBILITY_SCRIPT,
                            COMMITTEE_LIFECYCLE_SCRIPT, SUBSCRIPTION_SEPAY_SCRIPT, THEME_SCRIPT, PROFILE_SHARE_SCRIPT,
                            SELECTION_SCRIPT, POST_MEDIA_SCRIPT, REVIEW_SCRIPT,
                            "V29__restoration_package_orders.sql", "V30__event_budget_and_collection_close.sql",
                            "V31__event_budget_append_items.sql", "V32__expanded_kinship_terms.sql",
                            "V33__donation_campaign_notices.sql", "V34__platform_daily_stats.sql",
                            "V35__sandbox_payment_optional_sender.sql", "V36__standalone_restoration_quota.sql", "V37__single_clan_administrator.sql",
                            "V38__refund_recipient_confirmation.sql",
                            "V39__clan_heritage_profile.sql", "V40__family_branches.sql", "V41__clan_succession.sql", "V42__genealogy_imports.sql", "V43__branch_graph_scope_indexes.sql", "V44__event_recurrence_and_excel.sql", "V45__branch_media_albums.sql", "V46__branch_management_and_events.sql", "V47__relationship_historical_record.sql", "V48__inactivity_succession.sql", "V49__tree_presentations.sql"));
                }
                int index = 0;
                while (rows.next()) {
                    if (index >= orderedScripts.size() || !row(rows, Integer.toString(index + 1), orderedScripts.get(index))) {
                        throw existingTarget();
                    }
                    index++;
                }
                if (index == 0) {
                    throw existingTarget();
                }
            }
            return;
        }
        long objects = count(c, "select count(*) from pg_catalog.pg_class r join pg_catalog.pg_namespace n on n.oid=r.relnamespace "
                + "where n.nspname !~ '^pg_' and n.nspname<>'information_schema'")
                + count(c, "select count(*) from pg_catalog.pg_proc p join pg_catalog.pg_namespace n on n.oid=p.pronamespace "
                + "where n.nspname !~ '^pg_' and n.nspname<>'information_schema'")
                + count(c, "select count(*) from pg_catalog.pg_type t join pg_catalog.pg_namespace n on n.oid=t.typnamespace "
                + "where n.nspname !~ '^pg_' and n.nspname<>'information_schema'")
                + count(c, "select count(*) from pg_catalog.pg_namespace where nspname !~ '^pg_' "
                + "and nspname not in ('public','information_schema')");
        if (objects != 0) {
            throw existingTarget();
        }
    }

    private boolean localHistory() {
        return Arrays.asList(environment.getActiveProfiles()).contains(LOCAL_PROFILE);
    }

    private boolean row(ResultSet rows, String version, String script) throws SQLException {
        return version.equals(rows.getString(1)) && "SQL".equals(rows.getString(2))
                && script.equals(rows.getString(3)) && rows.getBoolean(4);
    }

    private long count(Connection c, String sql) throws SQLException {
        try (var statement = c.createStatement(); var rows = statement.executeQuery(sql)) {
            if (!rows.next()) {
                throw existingTarget();
            }
            return rows.getLong(1);
        }
    }

    private IllegalStateException existingTarget() {
        return new IllegalStateException("Fresh upgrade refuses existing schema or a different migration lineage");
    }
}
