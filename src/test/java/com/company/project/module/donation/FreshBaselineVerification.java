package com.company.project.module.donation;

import com.company.project.common.config.FreshPostgresMigrationStrategy;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.flywaydb.core.Flyway;
import org.flywaydb.core.api.FlywayException;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.mock.env.MockEnvironment;
import javax.sql.DataSource;
import java.net.URL;
import java.net.URLClassLoader;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.util.Enumeration;
import java.util.Map;
import java.util.UUID;

import static com.company.project.module.donation.DonationHttpE2EVerification.require;

/** Opt-in schema gate. Never uses a user's existing database or enables providers. */
public final class FreshBaselineVerification {
    private static int cases;
    private static String prefix;
    private static DataSource server;
    private static Path output;

    public static void main(String[] args) {
        try {
            require("true".equals(System.getenv("DB_BASELINE_VERIFY")), "Explicit baseline verification opt-in required");
            output = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
            require(output.startsWith(Path.of(System.getenv("TEMP")).toRealPath())
                    && output.getFileName().toString().startsWith("vietlineage-donation01f-"), "Owned TEMP output required");
            String url = System.getenv("DB_URL");
            require(url != null && url.matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_reference"),
                    "Dedicated reference database required");
            prefix = url.substring(0, url.lastIndexOf('/') + 1);
            server = source(url);
            try (Connection c = server.getConnection()) {
                require(c.getMetaData().getDatabaseMajorVersion() == 16, "PostgreSQL 16 required");
                require(Path.of(text(c, "show data_directory")).toRealPath().equals(output.resolve("pgdata").toRealPath()),
                        "Existing cluster prohibited");
                require(number(c, "select count(*) from pg_tables where schemaname='public'") == 0, "Reference database must be empty");
            }
            Flyway legacy = legacy(server);
            require(legacy.migrate().migrationsExecuted == 4, "Legacy chain did not apply all four immutable migrations");
            pass("legacy-V1-V4-reference");
            DataSource fresh = database();
            Flyway bootstrap = fresh(fresh, null);
            strategy().migrate(bootstrap);
            try (Connection c = fresh.getConnection()) {
                require(number(c, "select count(*) from public.flyway_schema_history") == 1
                        && number(c, "select count(*) from public.flyway_schema_history where version='1' and type='SQL' and success "
                        + "and script='" + FreshPostgresMigrationStrategy.SCRIPT + "'") == 1, "Fresh history is not exactly one V1");
                require(number(c, "select count(*) from pg_tables where schemaname='public'") == 64, "Fresh table count differs");
                require(number(c, "select count(*) from pg_sequences where schemaname='public'") == 60, "Fresh sequence count differs");
                require(number(c, "select count(*) from pg_constraint where connamespace='public'::regnamespace and not convalidated") == 0,
                        "Fresh constraints must be validated");
            }
            pass("cold-start-one-V1-63-app-tables-60-sequences");
            require(DonationBackupVerification.schemaFingerprint(server).equals(DonationBackupVerification.schemaFingerprint(fresh)),
                    "Fresh schema differs from immutable legacy chain");
            pass("complete-canonical-schema-equivalence");
            Object snapshot = DonationBackupVerification.databaseFingerprint(fresh);
            strategy().migrate(bootstrap);
            require(bootstrap.migrate().migrationsExecuted == 0
                    && snapshot.equals(DonationBackupVerification.databaseFingerprint(fresh)), "Replay changed schema/history/data/sequences");
            pass("fresh-replay-no-op");
            Object legacySnapshot = DonationBackupVerification.databaseFingerprint(server);
            refuses(server);
            require(legacySnapshot.equals(DonationBackupVerification.databaseFingerprint(server)), "Legacy history changed on refusal");
            pass("legacy-SQL-history-refused-unchanged");

            DataSource existing = database();
            sql(existing, "create table public.preserved_probe(value integer);insert into public.preserved_probe values(42)");
            Object before = DonationBackupVerification.databaseFingerprint(existing);
            refuses(existing);
            require(before.equals(DonationBackupVerification.databaseFingerprint(existing)), "Nonempty database changed on refusal");
            pass("nonempty-no-history-refused-before-Flyway-write");

            DataSource based = database();
            sql(based, "create table public.preserved_probe(value integer);insert into public.preserved_probe values(42)");
            legacy(based).baseline();
            before = DonationBackupVerification.databaseFingerprint(based);
            refuses(based);
            require(before.equals(DonationBackupVerification.databaseFingerprint(based)), "BASELINE history changed on refusal");
            pass("legacy-BASELINE-1-refused-unchanged");

            DataSource otherSchema = database();
            sql(otherSchema, "create schema pgx_business;create table pgx_business.preserved_probe(value integer);"
                    + "insert into pgx_business.preserved_probe values(42)");
            refuses(otherSchema);
            try (Connection c = otherSchema.getConnection()) {
                require(number(c, "select sum(value) from pgx_business.preserved_probe") == 42
                        && number(c, "select count(*) from pg_tables where schemaname='public'") == 0, "Other-schema refusal mutated data/history");
            }
            pass("nonpublic-pgx-schema-refused-unchanged");

            DataSource functionOnly = database();
            sql(functionOnly, "create function public.preserved_probe() returns integer language sql as 'select 42'");
            before = DonationBackupVerification.databaseFingerprint(functionOnly);
            refuses(functionOnly);
            require(before.equals(DonationBackupVerification.databaseFingerprint(functionOnly)), "Function-only database changed");
            pass("function-only-database-refused");

            DataSource corrupted = database();
            strategy().migrate(fresh(corrupted, null));
            sql(corrupted, "update public.flyway_schema_history set checksum=checksum+1");
            before = DonationBackupVerification.databaseFingerprint(corrupted);
            boolean rejected = false;
            try {
                strategy().migrate(fresh(corrupted, null));
            } catch (FlywayException expected) {
                rejected = true;
            }
            require(rejected && before.equals(DonationBackupVerification.databaseFingerprint(corrupted)), "Checksum drift was repaired or ignored");
            pass("synthetic-checksum-drift-refused-without-repair");

            atomicFailure();
            Files.writeString(output.resolve("baseline-summary.json"), new ObjectMapper().writeValueAsString(Map.of(
                    "cases", cases, "failures", 0, "legacyVersions", 4, "freshVersions", 1, "applicationTables", 63,
                    "sequences", 60, "existingDatabaseUsed", false)), StandardCharsets.UTF_8);
            System.out.println("BASELINE SUMMARY cases=" + cases + " failures=0; one fresh V1; legacy chain preserved");
        } catch (Exception | AssertionError failure) {
            System.err.println("BASELINE FAIL type=" + failure.getClass().getSimpleName() + "; sensitive diagnostics suppressed");
            for (StackTraceElement frame : failure.getStackTrace()) {
                if (frame.getClassName().equals(FreshBaselineVerification.class.getName())) {
                    System.err.println("BASELINE location " + frame.getMethodName() + ":" + frame.getLineNumber());
                    break;
                }
            }
            System.exit(1);
        }
    }

    private static void atomicFailure() throws Exception {
        DataSource failed = database();
        Path classes = Files.createTempDirectory(output, "fault-classpath-");
        Path migration = classes.resolve("db/fresh-baseline/" + FreshPostgresMigrationStrategy.SCRIPT);
        Files.createDirectories(migration.getParent());
        try (var stream = FreshBaselineVerification.class.getClassLoader().getResourceAsStream("db/fresh-baseline/" + FreshPostgresMigrationStrategy.SCRIPT)) {
            require(stream != null, "Fresh script missing");
            Files.writeString(migration, new String(stream.readAllBytes(), StandardCharsets.UTF_8)
                    + "\nselect undefined_owned_baseline_probe();\n", StandardCharsets.UTF_8);
        }
        try (URLClassLoader loader = new FaultResources(classes.toUri().toURL())) {
            boolean rejected = false;
            try {
                strategy().migrate(fresh(failed, loader));
            } catch (FlywayException expected) {
                rejected = true;
            }
            try (Connection c = failed.getConnection()) {
                require(rejected && number(c, "select count(*) from pg_tables where schemaname='public' and tablename<>'flyway_schema_history'") == 0
                        && number(c, "select count(*) from pg_sequences where schemaname='public'") == 0
                        && number(c, "select count(*) from pg_proc where pronamespace='public'::regnamespace") == 0,
                        "Failed baseline left partially applied business DDL");
            }
        }
        pass("failed-single-V1-rolls-back-all-business-DDL");
    }

    private static DriverManagerDataSource source(String url) {
        return new DriverManagerDataSource(url, "vl_donation01f", "");
    }

    private static DataSource database() throws Exception {
        String name = "baseline01_" + UUID.randomUUID().toString().replace("-", "");
        try (Connection c = server.getConnection(); var statement = c.createStatement()) {
            statement.execute("create database " + name);
        }
        return source(prefix + name);
    }

    private static Flyway legacy(DataSource source) {
        return Flyway.configure().dataSource(source).locations("classpath:db/migration").target("4").schemas("public").defaultSchema("public")
                .baselineOnMigrate(false).cleanDisabled(true).load();
    }

    private static Flyway fresh(DataSource source, ClassLoader loader) {
        var configuration = loader == null ? Flyway.configure() : Flyway.configure(loader);
        return configuration.dataSource(source).locations(FreshPostgresMigrationStrategy.LOCATION).schemas("public").defaultSchema("public")
                .target("1").baselineOnMigrate(false).validateOnMigrate(true).cleanDisabled(true).outOfOrder(false).load();
    }

    private static FreshPostgresMigrationStrategy strategy() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("postgres", "postgres-fresh");
        return new FreshPostgresMigrationStrategy(environment);
    }

    private static void refuses(DataSource target) {
        boolean rejected = false;
        try {
            strategy().migrate(fresh(target, null));
        } catch (IllegalStateException expected) {
            rejected = "Fresh baseline refuses existing schema or a different migration lineage".equals(expected.getMessage());
        }
        require(rejected, "Existing target was not refused by the guard");
    }

    private static void sql(DataSource source, String sql) throws Exception {
        try (Connection c = source.getConnection(); var statement = c.createStatement()) {
            statement.execute(sql);
        }
    }

    private static long number(Connection c, String sql) throws Exception {
        try (var statement = c.createStatement(); var rows = statement.executeQuery(sql)) {
            require(rows.next(), "Missing scalar query result");
            return rows.getLong(1);
        }
    }

    private static String text(Connection c, String sql) throws Exception {
        try (var statement = c.createStatement(); var rows = statement.executeQuery(sql)) {
            require(rows.next(), "Missing scalar query result");
            return rows.getString(1);
        }
    }

    private static void pass(String label) {
        cases++;
        System.out.println("BASELINE | " + label + " | PASS");
    }

    private static final class FaultResources extends URLClassLoader {
        private FaultResources(URL root) {
            super(new URL[]{root}, FreshBaselineVerification.class.getClassLoader());
        }

        @Override
        public Enumeration<URL> getResources(String name) throws IOException {
            return name.startsWith("db/fresh-baseline") ? findResources(name) : super.getResources(name);
        }

        @Override
        public URL getResource(String name) {
            return name.startsWith("db/fresh-baseline") ? findResource(name) : super.getResource(name);
        }
    }
}
