package com.company.project.module.donation;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;

/** Same HTTP/parser/recovery tests against the owned native PostgreSQL fixture. */
@Tag("postgres-concurrency")
class SePayClockRecoveryPostgresIntegrationTest extends SePayDonationIntegrationTest {
    @BeforeEach
    void ownedDatabase() {
        assertThat(jdbc.queryForObject("select current_database()", String.class)).isEqualTo("sepay_native");
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("sepay_test");
        assertThat(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class))
                .isBetween(160000, 169999);
    }
}
