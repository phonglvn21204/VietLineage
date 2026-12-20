package com.company.project.module.clan;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.boot.test.context.SpringBootTest;

/** Opt-in verification against the isolated SQL-replayed cluster, never the configured application DB. */
@Tag("postgres-concurrency")
@EnabledIfSystemProperty(named = "inactivity.postgres", matches = "true")
@SpringBootTest(properties = {
        "app.inactivity-succession.enabled=false",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:15491/codex_inactivity_canonical_tx",
        "spring.datasource.username=codex_inactivity",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.postgresql.Driver",
        "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=false",
        "spring.h2.console.enabled=false"
})
class InactivitySuccessionPostgresTest extends InactivitySuccessionIntegrationTest {
}
