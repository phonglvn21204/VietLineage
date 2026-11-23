package com.company.project.module.subscription;

import java.util.List;
import java.util.UUID;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@Tag("postgres-concurrency")
@EnabledIfSystemProperty(named = "subscription.sepay.postgres", matches = "true")
class SubscriptionSePayMigrationPostgresTest {
    @Test
    void fourHistoriesUpgradeWithoutRewritingAppliedRows() {
        String rootUrl = System.getProperty("subscription.sepay.test-url");
        assertThat(rootUrl).startsWith("jdbc:postgresql://127.0.0.1:15468/subscription_sepay_");
        var admin = new JdbcTemplate(new DriverManagerDataSource(rootUrl, "sepay_test", ""));
        List<String> expectedColumns = null;
        for (String folder : List.of("migration", "local-donation-migration", "fresh-upgrades", "local-donation-fresh-upgrades")) {
            String db = "subscription_sepay_" + UUID.randomUUID().toString().replace("-", "");
            admin.execute("create database " + db);
            var source = new DriverManagerDataSource(rootUrl.substring(0, rootUrl.lastIndexOf('/') + 1) + db, "sepay_test", "");
            var jdbc = new JdbcTemplate(source);
            String beforeTarget = folder.contains("fresh") ? (folder.startsWith("local") ? "21" : "20") : "24";
            String afterTarget = folder.contains("fresh") ? (folder.startsWith("local") ? "23" : "22") : "26";
            String[] locations = folder.contains("fresh")
                    ? new String[]{"classpath:db/fresh-baseline", "classpath:db/" + folder} : new String[]{"classpath:db/" + folder};
            Flyway.configure().dataSource(source).locations(locations).target(beforeTarget).load().migrate();
            var before = jdbc.queryForList("select version,script,checksum from flyway_schema_history order by installed_rank");
            assertThat(Flyway.configure().dataSource(source).locations(locations).target(afterTarget).load().migrate().migrationsExecuted).isEqualTo(2);
            assertThat(jdbc.queryForList("select version,script,checksum from flyway_schema_history order by installed_rank").subList(0, before.size())).isEqualTo(before);
            List<String> columns = jdbc.queryForList("select table_name || '.' || column_name || ':' || data_type from information_schema.columns where table_schema='public' and table_name in ('subscription_orders','subscription_sepay_events','clan_committee_terms','clan_committee_memberships') order by table_name,column_name", String.class);
            if (expectedColumns == null) {
                expectedColumns = columns;
            } else {
                assertThat(columns).isEqualTo(expectedColumns);
            }
            jdbc.update("insert into subscription_sepay_events(created_at,updated_at,environment,bank_account_xid,transaction_id,account_number,content,transfer_type,amount,bank_occurred_at,payload_digest,state) values(now(),now(),'SANDBOX','fixture','transaction','123456','fixture','credit',100,now(),repeat('a',64),'RECEIVED')");
            assertThatThrownBy(() -> jdbc.update("update subscription_sepay_events set amount=101")).isInstanceOf(RuntimeException.class);
            assertThatThrownBy(() -> jdbc.update("delete from subscription_sepay_events")).isInstanceOf(RuntimeException.class);
            assertThat(jdbc.queryForObject("select amount from subscription_sepay_events", Integer.class)).isEqualTo(100);
            Flyway.configure().dataSource(source).locations(locations).target(afterTarget).load().validate();
        }
    }
}
