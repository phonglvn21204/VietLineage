package com.company.project.module.familytree;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import java.nio.file.Path;

public final class DuplicateReviewPostgresGuard {
    private DuplicateReviewPostgresGuard() {}

    public static void configuration() {
        String url = System.getenv("SPRING_DATASOURCE_URL");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(focused|full|fresh_full)");
        assertThat(System.getenv("DB_URL")).isEqualTo(url);
        assertThat(System.getenv("DB_USER")).isEqualTo("vl_donation01f");
    }

    public static void database(DataSource source) throws Exception {
        configuration();
        Path root = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
        assertThat(root.startsWith(Path.of(System.getenv("TEMP")).toRealPath())).isTrue();
        try (var c = source.getConnection(); var s = c.createStatement(); var r = s.executeQuery("show data_directory")) {
            assertThat(c.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
            assertThat(r.next()).isTrue();
            assertThat(Path.of(r.getString(1)).toRealPath()).isEqualTo(root.resolve("pgdata").toRealPath());
        }
    }
}

