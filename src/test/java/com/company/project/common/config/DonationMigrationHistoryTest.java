package com.company.project.common.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.security.MessageDigest;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

class DonationMigrationHistoryTest {
    @Test
    void appliedLocalPayloadsRetainPreMergeChecksums() throws Exception {
        for (String[] script : new String[][]{
                {"local-donation-migration/V18__donation_sepay_bank_hub.sql", "8d4ebb787bbd01e933e1439b04685beee9c418a6b0f019ad3b8770a402695fa4"},
                {"local-donation-migration/V19__donation_sandbox_refunds.sql", "b27b335f8a74a6d7c42b1daaefbdaa031fa63832164924f7f5353bfe3b41ee57"},
                {"local-donation-migration/V20__event_finance.sql", "21ddc37aaa192cb88f7cc24a9d5de91b8f601e525abb590fa6e6fcad479e89df"},
                {"local-donation-fresh-upgrades/V14__genealogy_link_invitations.sql", "f401856390d23c4f2109e48cca8acf347fd70647525a78e0acd3859cc1e43551"},
                {"local-donation-fresh-upgrades/V15__donation_sepay_bank_hub.sql", "8d4ebb787bbd01e933e1439b04685beee9c418a6b0f019ad3b8770a402695fa4"},
                {"local-donation-fresh-upgrades/V16__donation_sandbox_refunds.sql", "b27b335f8a74a6d7c42b1daaefbdaa031fa63832164924f7f5353bfe3b41ee57"},
                {"local-donation-fresh-upgrades/V17__event_finance.sql", "21ddc37aaa192cb88f7cc24a9d5de91b8f601e525abb590fa6e6fcad479e89df"}
        }) {
            assertThat(HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes(script[0]))))
                    .as(script[0]).isEqualTo(script[1]);
        }
    }

    @Test
    void historiesShareCommonScriptsAndConvergeWithIdenticalPayloads() throws Exception {
        var resolver = new PathMatchingResourcePatternResolver();
        for (String folder : new String[]{"migration", "fresh-upgrades"}) {
            for (var script : resolver.getResources("classpath*:db/" + folder + "/V*.sql")) {
                String name = script.getFilename();
                int version = Integer.parseInt(name.substring(1, name.indexOf("__")));
                if (version <= (folder.equals("migration") ? 17 : 13)) {
                    assertThat(bytes("local-donation-" + folder + "/" + name)).isEqualTo(bytes(folder + "/" + name));
                }
            }
        }
        for (String[] pair : new String[][]{
                {"migration/V18__tree_navigation_links.sql", "local-donation-migration/V21__tree_navigation_links.sql"},
                {"migration/V19__clan_committee_terms_and_memberships.sql", "local-donation-migration/V22__clan_committee_terms_and_memberships.sql"},
                {"migration/V20__subscription_period_cancellation.sql", "local-donation-migration/V23__subscription_period_cancellation.sql"},
                {"migration/V21__donation_sepay_bank_hub.sql", "local-donation-migration/V18__donation_sepay_bank_hub.sql"},
                {"migration/V22__donation_sandbox_refunds.sql", "local-donation-migration/V19__donation_sandbox_refunds.sql"},
                {"migration/V25__event_responsible_user.sql", "local-donation-migration/V25__event_responsible_user.sql"},
                {"migration/V25__event_responsible_user.sql", "fresh-upgrades/V21__event_responsible_user.sql"},
                {"migration/V25__event_responsible_user.sql", "local-donation-fresh-upgrades/V22__event_responsible_user.sql"},
                {"migration/V24__donation_sandbox_payments.sql", "local-donation-migration/V24__donation_sandbox_payments.sql"},
                {"fresh-upgrades/V20__donation_sandbox_payments.sql", "local-donation-fresh-upgrades/V21__donation_sandbox_payments.sql"},
                {"migration/V24__donation_sandbox_payments.sql", "fresh-upgrades/V20__donation_sandbox_payments.sql"},
                {"migration/V26__committee_term_lifecycle.sql", "local-donation-migration/V26__committee_term_lifecycle.sql"},
                {"migration/V26__committee_term_lifecycle.sql", "fresh-upgrades/V22__committee_term_lifecycle.sql"},
                {"migration/V26__committee_term_lifecycle.sql", "local-donation-fresh-upgrades/V23__committee_term_lifecycle.sql"},
                {"migration/V27__subscription_sepay.sql", "local-donation-migration/V27__subscription_sepay.sql"},
                {"migration/V27__subscription_sepay.sql", "fresh-upgrades/V23__subscription_sepay.sql"},
                {"migration/V27__subscription_sepay.sql", "local-donation-fresh-upgrades/V24__subscription_sepay.sql"},
                {"migration/V23__event_finance.sql", "local-donation-migration/V20__event_finance.sql"},
                {"fresh-upgrades/V14__tree_navigation_links.sql", "local-donation-fresh-upgrades/V18__tree_navigation_links.sql"},
                {"fresh-upgrades/V15__subscription_period_cancellation.sql", "local-donation-fresh-upgrades/V20__subscription_period_cancellation.sql"},
                {"fresh-upgrades/V16__clan_committee_terms_and_memberships.sql", "local-donation-fresh-upgrades/V19__clan_committee_terms_and_memberships.sql"},
                {"fresh-upgrades/V17__donation_sepay_bank_hub.sql", "local-donation-fresh-upgrades/V15__donation_sepay_bank_hub.sql"},
                {"fresh-upgrades/V18__donation_sandbox_refunds.sql", "local-donation-fresh-upgrades/V16__donation_sandbox_refunds.sql"},
                {"fresh-upgrades/V19__event_finance.sql", "local-donation-fresh-upgrades/V17__event_finance.sql"}}) {
            assertThat(bytes(pair[0])).as(pair[0]).isEqualTo(bytes(pair[1]));
        }
    }

    @Test
    void selectableHistoriesHaveExactlyOneScriptPerVersion() throws Exception {
        var resolver = new PathMatchingResourcePatternResolver();
        Map<String, Integer> targets = Map.of("migration", 50, "committee-local-migration", 50,
                "fresh-upgrades", Integer.parseInt(FreshPostgresUpgradeStrategy.TARGET),
                "local-donation-migration", 50,
                "local-donation-fresh-upgrades", Integer.parseInt(FreshPostgresUpgradeStrategy.LOCAL_TARGET));
        for (String folder : targets.keySet()) {
            Set<Integer> versions = new HashSet<>();
            for (var script : resolver.getResources("classpath*:db/" + folder + "/V*.sql")) {
                String name = script.getFilename();
                assertThat(versions.add(Integer.parseInt(name.substring(1, name.indexOf("__")))))
                        .as(folder + "/" + name).isTrue();
            }
            int first = folder.contains("fresh") ? 2 : 1;
            assertThat(versions).as(folder).containsExactlyInAnyOrderElementsOf(
                    IntStream.rangeClosed(first, targets.get(folder)).boxed().toList());
        }
    }

    private byte[] bytes(String path) throws Exception {
        try (var input = new ClassPathResource("db/" + path).getInputStream()) {
            return new String(input.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n").getBytes(StandardCharsets.UTF_8);
        }
    }
}
