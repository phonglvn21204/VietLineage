package com.company.project.module.website;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;
import java.nio.file.Path;
import java.sql.DriverManager;

/** Reject foreign native targets before Spring/Flyway; no secret or driver cause in errors. */
public final class LocalSharingNativeGuard implements ExecutionCondition {
    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        requireTarget();
        return ConditionEvaluationResult.enabled("Owned native local policy test");
    }

    static Path requireTarget() {
        try {
            String url = System.getenv("DB_URL");
            if (url == null || !url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(full|fresh_full|focused|http|website_local)")
                    || !url.equals(System.getenv("SPRING_DATASOURCE_URL")) || !"vl_donation01f".equals(System.getenv("DB_USER"))
                    || (System.getProperty("spring.datasource.url") != null && !url.equals(System.getProperty("spring.datasource.url")))) {
                throw new IllegalStateException();
            }
            Path root = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
            if (!root.startsWith(Path.of(System.getenv("TEMP")).toRealPath())
                    || !root.getFileName().toString().matches("vietlineage-donation01f-[A-Za-z0-9_-]+")
                    || !Path.of("").toRealPath().equals(root.resolve("source").toRealPath())) {
                throw new IllegalStateException();
            }
            try (var connection = DriverManager.getConnection(url, "vl_donation01f", "")) {
                connection.setReadOnly(true);
                if (!url.equals(connection.getMetaData().getURL()) || !"PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())
                        || connection.getMetaData().getDatabaseMajorVersion() != 16) {
                    throw new IllegalStateException();
                }
                try (var statement = connection.createStatement(); var rows = statement.executeQuery("show data_directory")) {
                    if (!rows.next() || !root.resolve("pgdata").toRealPath().equals(Path.of(rows.getString(1)).toRealPath())) {
                        throw new IllegalStateException();
                    }
                }
            }
            return root;
        } catch (Exception failure) {
            throw new IllegalStateException("Local policy safety gate failed before Spring startup");
        }
    }
}
