package com.company.project.module.event;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.service.StorageService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManagerFactory;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.ContextConfiguration;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

/** Opt-in, read-only startup gate. Never runs fixtures against the preserved database. */
@EnabledIfSystemProperty(named = "vietlineage.schema.startup.verify", matches = "true")
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"app.event-reminders.enabled=false", "server.address=127.0.0.1",
                "management.health.mail.enabled=false"})
@ActiveProfiles("postgres")
@ContextConfiguration(initializers = ExistingDatabaseStartupVerification.DatabaseGuard.class)
class ExistingDatabaseStartupVerification {
    @Autowired private DataSource dataSource;
    @Autowired private EntityManagerFactory entityManagerFactory;
    @Autowired private Environment environment;
    @LocalServerPort private int port;
    @MockBean private TwilioVerifyClient twilio;
    @MockBean private MailService mail;
    @MockBean private GoongMapsService goong;
    @MockBean private StorageService storage;
    @MockBean private EvidenceFileStorage evidence;

    @Test
    void upgradedSchemaStartsAndHealthRespondsWithoutProviderCalls() throws Exception {
        assertThat(entityManagerFactory.isOpen()).isTrue();
        try (Connection connection = dataSource.getConnection()) {
            connection.setReadOnly(true);
            assertThat(connection.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
            assertThat(scalar(connection, "select count(*) from pg_tables where schemaname='public' "
                    + "and tablename<>'flyway_schema_history'")).isEqualTo(52);
            assertThat(scalar(connection, "select count(*) from pg_constraint c join pg_namespace n "
                    + "on n.oid=c.connamespace where n.nspname='public' and not c.convalidated")).isZero();
            assertThat(scalar(connection, "select count(*) from pg_constraint where conrelid='events'::regclass "
                    + "and conname like 'ck_events_%' and convalidated")).isEqualTo(4);
            assertThat(scalar(connection, "select count(*) from pg_constraint where conrelid='event_media_uploads'::regclass "
                    + "and conname in ('uk_event_media_upload_source','uk_event_media_upload_sealed',"
                    + "'uk_event_media_upload_asset','fk_event_media_upload_event','fk_event_media_upload_user',"
                    + "'fk_event_media_upload_asset','ck_event_media_upload') and convalidated")).isEqualTo(7);
            if (environment.getProperty("spring.flyway.enabled", Boolean.class, true)) {
                assertThat(scalar(connection, "select count(*) from flyway_schema_history "
                        + "where version='1' and type='BASELINE' and success")).isEqualTo(1);
            } else {
                assertThat(scalar(connection, "select count(*) from pg_tables where schemaname='public' "
                        + "and tablename='flyway_schema_history'")).isZero();
            }
        }
        Process request = new ProcessBuilder(List.of("curl.exe", "-sS", "--max-time", "10", "-w", "\n%{http_code}",
                "http://127.0.0.1:" + port + "/actuator/health"))
                .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        boolean completed = request.waitFor(Duration.ofSeconds(15).toMillis(), TimeUnit.MILLISECONDS);
        if (!completed) {
            request.destroyForcibly();
        }
        assertThat(completed).isTrue();
        assertThat(request.exitValue()).isZero();
        String response = new String(request.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
        int separator = response.lastIndexOf('\n');
        assertThat(separator).isGreaterThanOrEqualTo(0);
        assertThat(response.substring(separator + 1)).isEqualTo("200");
        var json = new ObjectMapper().readTree(response.substring(0, separator));
        assertThat(json.path("status").asText()).isEqualTo("UP");
        verifyNoInteractions(twilio, mail, goong, storage, evidence);
    }

    private long scalar(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getLong(1);
        }
    }

    public static class DatabaseGuard implements ApplicationContextInitializer<ConfigurableApplicationContext> {
        @Override
        public void initialize(ConfigurableApplicationContext context) {
            Environment env = context.getEnvironment();
            String url = env.getProperty("spring.datasource.url", "");
            if (!url.matches("jdbc:postgresql://(?:localhost|127\\.0\\.0\\.1):15433/"
                    + "(?:vietlineage_test|genealogy_upgrade_[a-z0-9_]+)$")
                    || !"validate".equals(env.getProperty("spring.jpa.hibernate.ddl-auto"))
                    || env.getProperty("spring.flyway.baseline-on-migrate", Boolean.class, false)
                    || env.getProperty("app.event-reminders.enabled", Boolean.class, false)) {
                throw new IllegalStateException("Read-only existing-database startup guard rejected configuration");
            }
        }
    }
}
