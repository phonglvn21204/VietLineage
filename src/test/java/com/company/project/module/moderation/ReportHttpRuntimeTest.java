package com.company.project.module.moderation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportHttpRuntimeTest {
    private static final String URL = "jdbc:postgresql://127.0.0.1:15442/donation01f_0123456789abcdef0123456789abcdef_report_http";
    @TempDir Path temp;

    @Test
    void acceptsOnlyOwnedSourceAndExactHttpOrRestoreDatabase() throws Exception {
        Path root = root();
        assertThat(validate("true", URL, "vl_donation01f", root, root.resolve("source")).url()).isEqualTo(URL);
        assertThat(validate("true", URL.replace("_http", "_restore"), "vl_donation01f", root, root.resolve("source")).user())
                .isEqualTo("vl_donation01f");
    }

    @ParameterizedTest
    @ValueSource(strings = {"jdbc:postgresql://localhost:5432/vietlineage", "jdbc:postgresql://localhost:15433/vietlineage_test",
            "jdbc:h2:mem:test", "jdbc:postgresql://127.0.0.1:15442/donation01f_0123456789abcdef0123456789abcdef_http",
            "jdbc:postgresql://127.0.0.1:15442/donation01f_0123456789abcdef0123456789abcdef_report_http?currentSchema=public",
            "jdbc:postgresql://192.0.2.1:15442/donation01f_0123456789abcdef0123456789abcdef_report_http"})
    void rejectsOtherTargetsBeforeAnyConnection(String url) throws Exception {
        Path root = root();
        assertThatThrownBy(() -> validate("true", url, "vl_donation01f", root, root.resolve("source"))).isInstanceOf(AssertionError.class);
    }

    @Test
    void rejectsMissingOptIn() throws Exception {
        Path root = root();
        assertThatThrownBy(() -> validate(null, URL, "vl_donation01f", root, root.resolve("source"))).isInstanceOf(AssertionError.class);
    }

    @Test
    void rejectsOtherRole() throws Exception {
        Path root = root();
        assertThatThrownBy(() -> validate("true", URL, "postgres", root, root.resolve("source"))).isInstanceOf(AssertionError.class);
    }

    @Test
    void rejectsWorkspaceOutsideSnapshot() throws Exception {
        Path root = root();
        assertThatThrownBy(() -> validate("true", URL, "vl_donation01f", root, temp)).isInstanceOf(AssertionError.class);
    }

    @Test
    void rejectsUnownedOutputName() throws Exception {
        Path root = Files.createDirectory(temp.resolve("other"));
        Files.createDirectory(root.resolve("source"));
        assertThatThrownBy(() -> validate("true", URL, "vl_donation01f", root, root.resolve("source"))).isInstanceOf(AssertionError.class);
    }

    private Path root() throws Exception {
        Path root = Files.createDirectory(temp.resolve("vietlineage-donation01f-unit"));
        Files.createDirectory(root.resolve("source"));
        return root;
    }

    private ReportHttpRuntime.Target validate(String optIn, String url, String user, Path root, Path cwd) throws Exception {
        return ReportHttpRuntime.validate(optIn, url, user, root, cwd, temp);
    }
}
