package com.company.project.module.subscription;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.test.context.TestPropertySource;

@Tag("postgres-concurrency")
@EnabledIfSystemProperty(named = "subscription.sepay.postgres", matches = "true")
@TestPropertySource(properties = {
        "spring.datasource.url=${subscription.sepay.test-url}",
        "spring.datasource.username=sepay_test", "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.postgresql.Driver", "spring.jpa.hibernate.ddl-auto=validate",
        "spring.flyway.enabled=true", "spring.flyway.locations=classpath:db/migration"})
class SubscriptionSePayPostgresIntegrationTest extends SubscriptionSePayIntegrationTest {
}
