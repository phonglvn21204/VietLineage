package com.company.project.common.config;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Map;
import java.util.zip.CRC32;
import org.springframework.boot.context.config.ConfigDataEnvironmentPostProcessor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.autoconfigure.flyway.FlywayProperties;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.core.env.SystemEnvironmentPropertySource;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;

import static org.assertj.core.api.Assertions.assertThat;

class CommitteeLocalMigrationHistoryTest {
    @Test
    void explicitLocalEnvironmentOverridesOldPostgresOnlyRunConfiguration() {
        var environment = new StandardEnvironment();
        environment.setActiveProfiles("postgres");
        environment.getPropertySources().addFirst(new SystemEnvironmentPropertySource("localEnvFile", Map.of(
                "SPRING_FLYWAY_LOCATIONS", "classpath:db/committee-local-migration",
                "SPRING_FLYWAY_TARGET", "27",
                "SPRING_FLYWAY_BASELINE_ON_MIGRATE", "false",
                "SPRING_FLYWAY_VALIDATE_ON_MIGRATE", "true",
                "SPRING_FLYWAY_CLEAN_DISABLED", "true",
                "SPRING_FLYWAY_OUT_OF_ORDER", "false")));
        ConfigDataEnvironmentPostProcessor.applyTo(environment);
        var properties = Binder.get(environment).bind("spring.flyway", FlywayProperties.class).get();
        assertThat(properties.getLocations()).containsExactly("classpath:db/committee-local-migration");
        assertThat(properties.getTarget()).isEqualTo("27");
        assertThat(properties.isValidateOnMigrate()).isTrue();
        assertThat(properties.isCleanDisabled()).isTrue();
        assertThat(properties.isBaselineOnMigrate()).isFalse();
        assertThat(properties.isOutOfOrder()).isFalse();
    }

    @Test
    void preservesAppliedCommitteeChecksumAndEveryCommonPayload() throws Exception {
        CRC32 checksum = new CRC32();
        for (String line : sql("committee-local-migration/V21__committee_term_lifecycle.sql").split("\n")) {
            checksum.update(line.getBytes(StandardCharsets.UTF_8));
        }
        assertThat((int) checksum.getValue()).isEqualTo(-329689700);
        var versions = new HashSet<Integer>();
        for (var file : new PathMatchingResourcePatternResolver().getResources("classpath:db/committee-local-migration/V*.sql")) {
            String name = file.getFilename();
            int version = Integer.parseInt(name.substring(1, name.indexOf("__")));
            assertThat(versions.add(version)).isTrue();
            if (version <= 20) {
                assertThat(sql("committee-local-migration/" + name)).isEqualTo(sql("migration/" + name));
            } else if (version >= 22 && version <= 25) {
                assertThat(sql("committee-local-migration/" + name))
                        .isEqualTo(sql("migration/V" + (version - 1) + name.substring(name.indexOf("__"))));
            } else if (version == 26) {
                assertThat(sql("committee-local-migration/" + name))
                        .isEqualTo(sql("migration/V27__subscription_sepay.sql"));
            } else if (version == 27) {
                assertThat(sql("committee-local-migration/" + name))
                        .isEqualTo(sql("migration/V25__event_responsible_user.sql"));
            }
        }
        assertThat(versions).hasSize(29).contains(1, 21, 26, 27, 28, 29);
    }

    private String sql(String path) throws Exception {
        try (var in = new ClassPathResource("db/" + path).getInputStream()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8).replace("\r\n", "\n");
        }
    }
}
