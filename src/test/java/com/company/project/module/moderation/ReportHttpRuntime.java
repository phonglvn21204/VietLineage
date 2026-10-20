package com.company.project.module.moderation;

import javax.sql.DataSource;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;

/** Test-only pre-connection guard. This is not an operational deployment policy. */
final class ReportHttpRuntime {
    private ReportHttpRuntime() {
    }

    static Target validate(String optIn, String url, String user, Path output, Path cwd, Path temp) throws Exception {
        require("true".equals(optIn), "Explicit Report HTTP opt-in required");
        require(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_report_(http|restore)"),
                "Dedicated Report database required");
        require("vl_donation01f".equals(user), "Dedicated test role required");
        Path root = output.toRealPath();
        require(root.startsWith(temp.toRealPath()) && root.getFileName().toString().matches("vietlineage-donation01f-[A-Za-z0-9_-]+"),
                "Owned TEMP output required");
        require(cwd.toRealPath().equals(root.resolve("source").toRealPath()), "Owned source snapshot required");
        return new Target(url, root, user);
    }

    static Target beforeSpring(String url) throws Exception {
        Target target = validate(System.getenv("REPORT_HTTP_E2E"), url, System.getenv("DB_USER"),
                Path.of(System.getenv("DONATION01F_OUTPUT")), Path.of("."), Path.of(System.getenv("TEMP")));
        try (Connection connection = DriverManager.getConnection(target.url(), target.user(), "")) {
            attest(target, connection);
        }
        return target;
    }

    static void attest(Target target, DataSource source) throws Exception {
        try (Connection connection = source.getConnection()) {
            attest(target, connection);
        }
    }

    private static void attest(Target target, Connection connection) throws Exception {
        require(target.url().equals(connection.getMetaData().getURL())
                && "PostgreSQL".equals(connection.getMetaData().getDatabaseProductName()), "Effective JDBC mismatch");
        try (var query = connection.createStatement(); var row = query.executeQuery(
                "select current_setting('server_version_num')::integer,current_setting('data_directory'),current_user,inet_server_port()")) {
            require(row.next() && row.getInt(1) >= 160000 && row.getInt(1) < 170000, "PostgreSQL 16 required");
            require(Path.of(row.getString(2)).toRealPath().equals(target.output().resolve("pgdata").toRealPath())
                    && target.user().equals(row.getString(3)) && row.getInt(4) == 15442, "Unowned PostgreSQL runtime");
        }
    }

    static void require(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("Report HTTP verification: " + message);
        }
    }

    record Target(String url, Path output, String user) {
    }
}
