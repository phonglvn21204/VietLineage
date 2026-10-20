package com.company.project.module.website;

import org.junit.jupiter.api.extension.ConditionEvaluationResult;
import org.junit.jupiter.api.extension.ExecutionCondition;
import org.junit.jupiter.api.extension.ExtensionContext;

import java.nio.file.Path;
import java.sql.DriverManager;

/** Test-only: reject foreign targets before Spring can migrate or initialize them. */
public final class WebsiteLoadGuard implements ExecutionCondition {
    @Override
    public ConditionEvaluationResult evaluateExecutionCondition(ExtensionContext context) {
        requireOwnedTarget();
        return ConditionEvaluationResult.enabled("Owned synthetic PostgreSQL16 Website load target");
    }

    static Path requireOwnedTarget() {
        try {
            String url = System.getenv("DB_URL");
            if (!"true".equals(System.getenv("WEBSITE_LOAD_VERIFY")) || url == null
                    || !url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_website_load")
                    || !url.equals(System.getenv("SPRING_DATASOURCE_URL"))
                    || !"vl_donation01f".equals(System.getenv("DB_USER"))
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
                if (!url.equals(connection.getMetaData().getURL())
                        || !"PostgreSQL".equals(connection.getMetaData().getDatabaseProductName())
                        || connection.getMetaData().getDatabaseMajorVersion() != 16) {
                    throw new IllegalStateException();
                }
                try (var statement = connection.createStatement(); var rows = statement.executeQuery("show data_directory")) {
                    if (!rows.next() || !Path.of(rows.getString(1)).toRealPath().equals(root.resolve("pgdata").toRealPath())) {
                        throw new IllegalStateException();
                    }
                }
            }
            return root;
        } catch (Exception failure) {
            // Driver messages and target credentials must not enter test reports.
            throw new IllegalStateException("Website load safety gate failed before Spring startup");
        }
    }
}
