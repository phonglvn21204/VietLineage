import com.company.project.module.familytree.support.VietnameseNameNormalizer;

import org.flywaydb.core.Flyway;

import java.sql.Connection;
import java.sql.DriverManager;
import java.text.Normalizer;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;

/**
 * Source-launch with the compiled project/dependency classpath. Dry-run by default; prints counts,
 * never profile values.
 */
public class GenealogySchemaMaintenance {
    public static void main(String[] args) {
        String action = args.length == 0 ? "dry-run" : args[0];
        if (!Set.of("dry-run", "rebuild-search", "mark-baseline").contains(action)) {
            System.err.println("Use dry-run, rebuild-search or mark-baseline");
            System.exit(2);
        }
        String url = System.getenv("DB_URL"),
                user = System.getenv("DB_USER"),
                pass = System.getenv("DB_PASS");
        if (url == null || !url.startsWith("jdbc:postgresql:") || user == null) {
            System.err.println("Set PostgreSQL DB_URL and DB_USER (credentials are never printed)");
            System.exit(2);
        }
        if (!action.equals("dry-run")
                && !"true".equals(System.getenv("GENEALOGY_MAINTENANCE_MODE"))) {
            System.err.println(
                    "Stop the API, verify the backup, then set GENEALOGY_MAINTENANCE_MODE=true");
            System.exit(2);
        }
        try (Connection connection =
                DriverManager.getConnection(url, user, pass == null ? "" : pass)) {
            connection.setAutoCommit(false);
            if (action.equals("mark-baseline")) {
                if (!"true".equals(System.getenv("GENEALOGY_SCHEMA_VALIDATED"))) {
                    throw new IllegalStateException();
                }
                try (var st = connection.createStatement();
                        var rs =
                                st.executeQuery(
                                        "select to_regclass('public.flyway_schema_history') is null")) {
                    rs.next();
                    if (!rs.getBoolean(1)) {
                        throw new IllegalStateException();
                    }
                }
                connection.rollback();
                Flyway.configure()
                        .dataSource(url, user, pass == null ? "" : pass)
                        .baselineVersion("1")
                        .baselineDescription("Verified VietLineage genealogy schema")
                        .load()
                        .baseline();
                System.out.println("Verified schema registered as Flyway baseline 1");
                return;
            }
            try (var st = connection.createStatement();
                    var rs =
                            st.executeQuery(
                                    "select count(*), count(*) filter (where normalized_name is null or folded_name is null) from family_members")) {
                rs.next();
                System.out.printf(
                        Locale.ROOT,
                        "Profiles=%d; missing search values=%d%n",
                        rs.getLong(1),
                        rs.getLong(2));
            }
            if (action.equals("dry-run")) {
                connection.rollback();
                return;
            }
            // Same database tree lock as API writers, before first profile read. Run offline to
            // bound lock duration.
            try (var st = connection.createStatement();
                    var rs =
                            st.executeQuery("select id from family_trees order by id for update")) {
                while (rs.next()) {}
            }
            long changed = 0, last = 0;
            try (var select =
                            connection.prepareStatement(
                                    "select id,full_name,hometown,normalized_name,folded_name,normalized_hometown from family_members where id>? order by id limit 500");
                    var update =
                            connection.prepareStatement(
                                    "update family_members set normalized_name=?,folded_name=?,normalized_hometown=?,version=version+1,updated_at=current_timestamp where id=?")) {
                while (true) {
                    select.setLong(1, last);
                    int rows = 0;
                    try (var rs = select.executeQuery()) {
                        while (rs.next()) {
                            rows++;
                            last = rs.getLong(1);
                            String name = rs.getString(2), town = rs.getString(3);
                            String normalized = VietnameseNameNormalizer.search(name),
                                    folded =
                                            name == null
                                                    ? null
                                                    : Normalizer.normalize(
                                                                    name, Normalizer.Form.NFC)
                                                            .toLowerCase(Locale.ROOT),
                                    hometown = VietnameseNameNormalizer.search(town);
                            if (Objects.equals(normalized, rs.getString(4))
                                    && Objects.equals(folded, rs.getString(5))
                                    && Objects.equals(hometown, rs.getString(6))) {
                                continue;
                            }
                            update.setString(1, normalized);
                            update.setString(2, folded);
                            update.setString(3, hometown);
                            update.setLong(4, last);
                            update.addBatch();
                            changed++;
                        }
                    }
                    update.executeBatch();
                    if (rows < 500) {
                        break;
                    }
                }
            }
            last = 0;
            try (var select =
                            connection.prepareStatement(
                                    "select id,name_value,normalized_value from member_names where id>? order by id limit 500");
                    var update =
                            connection.prepareStatement(
                                    "update member_names set normalized_value=?,updated_at=current_timestamp where id=?")) {
                while (true) {
                    select.setLong(1, last);
                    int rows = 0;
                    try (var rs = select.executeQuery()) {
                        while (rs.next()) {
                            rows++;
                            last = rs.getLong(1);
                            String normalized = VietnameseNameNormalizer.search(rs.getString(2));
                            if (Objects.equals(normalized, rs.getString(3))) {
                                continue;
                            }
                            update.setString(1, normalized);
                            update.setLong(2, last);
                            update.addBatch();
                            changed++;
                        }
                    }
                    update.executeBatch();
                    if (rows < 500) {
                        break;
                    }
                }
            }
            if (changed > 0) {
                try (var st = connection.createStatement()) {
                    st.executeUpdate(
                            "update family_trees set version=version+1,updated_at=current_timestamp");
                }
            }
            connection.commit();
            System.out.println("Search values rebuilt; changed rows=" + changed);
        } catch (Exception ex) {
            System.err.println(
                    "Maintenance failed. Do not start the API until schema/backfill has been verified; inspect restricted DB diagnostics.");
            System.exit(1);
        }
    }
}
