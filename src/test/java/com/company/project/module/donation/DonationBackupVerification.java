package com.company.project.module.donation;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.company.project.common.config.FreshPostgresMigrationStrategy;
import org.postgresql.util.PSQLException;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

import static com.company.project.module.donation.DonationHttpE2EVerification.require;

/** Synthetic financial backup gate; called only by the opt-in standalone harness. */
public final class DonationBackupVerification {
    private final DataSource original;
    private final Path output;
    private Fingerprint expected;

    DonationBackupVerification(DataSource original, Path output) {
        this.original = original;
        this.output = output;
    }

    void capture() throws Exception {
        try (Connection c = original.getConnection()) {
            financialInvariants(c);
            expected = fingerprint(c);
        }
        require(expected.tables().size() == 72, "Expected 71 application tables plus Flyway history");
        require(expected.tables().containsKey("website_access_grants") && expected.tables().containsKey("website_access_budgets"),
                "Website sharing tables missing from backup fingerprint");
        require(expected.tables().containsKey("report_histories") && expected.tables().containsKey("report_context_actors"),
                "Report foundation tables missing from backup fingerprint");
        require(expected.sequences().size() == 63, "Expected all 63 current-release sequences");
        require(expected.sequences().containsKey("report_histories_id_seq")
                && expected.sequences().containsKey("report_context_actors_id_seq"), "Report identity sequences missing from backup");
        System.out.println("BACKUP capture PASS: all public table rows, sequences, constraints/indexes/functions/triggers");
    }

    String restore(String originalUrl) throws Exception {
        String database = originalUrl.substring(originalUrl.lastIndexOf('/') + 1);
        require(database.matches("donation01f_[a-f0-9]{32}_http"), "Unexpected source database");
        String restored = database.replace("_http", "_restore");
        Path bin = Path.of(System.getenv("DONATION01F_PG_BIN")).toRealPath();
        Path backup = output.resolve("synthetic-donation-financial.dump");
        List<String> server = List.of("-h", "127.0.0.1", "-p", "15442", "-U", "vl_donation01f", "--no-password");
        pg(bin, "createdb", concat(server, List.of(restored)));
        pg(bin, "pg_dump", concat(server, List.of("-d", database, "-Fc", "-f", backup.toString())));
        require(Files.size(backup) > 0, "Empty backup");
        pg(bin, "pg_restore", List.of("--list", backup.toString()));
        pg(bin, "pg_restore", concat(server, List.of("-d", restored, "--single-transaction", "--exit-on-error", backup.toString())));
        System.out.println("BACKUP custom archive readable; bytes=" + Files.size(backup) + "; restored into a new owned database");
        return originalUrl.substring(0, originalUrl.lastIndexOf('/') + 1) + restored;
    }

    void assertRestored(DataSource restored) throws Exception {
        try (Connection c = restored.getConnection()) {
            Fingerprint actual = fingerprint(c);
            require(expected.tables().equals(actual.tables()), "Restored row fingerprint differs");
            require(expected.sequences().equals(actual.sequences()), "Restored sequence fingerprint differs");
            require(expected.schema().equals(actual.schema()), "Restored canonical schema fingerprint differs");
            financialInvariants(c);
        }
        System.out.println("BACKUP RESTORE PASS: complete row/sequence/schema fingerprints and financial invariants match");
    }

    void constraintProbes(DataSource restored) throws Exception {
        try (Connection c = restored.getConnection()) {
            String duplicate = "insert into donation_bank_transactions "
                    + "(id,created_at,updated_at,donation_id,account_identity_id,recorded_by_id,direction,reference_namespace,reference_scope,reference_value,amount,bank_occurred_at) "
                    + "select 1000000+id,created_at,updated_at,donation_id,account_identity_id,recorded_by_id,direction,reference_namespace,reference_scope,reference_value,amount,bank_occurred_at "
                    + "from donation_bank_transactions order by id limit 1";
            rejected(c, "duplicate-bank-transaction", duplicate, "23505", "uk_donation_bank_transaction");
            rejected(c, "immutable-bank-history", "update donation_bank_transactions set updated_at=updated_at",
                    "23514", "ck_donation_immutable_history");
            rejected(c, "immutable-financial-journal", "delete from donation_financial_entries",
                    "23514", "ck_donation_immutable_history");
            rejected(c, "immutable-proof", "update donation_proofs set updated_at=updated_at",
                    "23514", "ck_donation_immutable_history");
            rejected(c, "immutable-applied-command", "delete from donation_commands", "23514", "ck_donation_append_only");
            rejected(c, "immutable-account-snapshot", "update fund_account_versions set updated_at=updated_at",
                    "23514", "ck_donation_append_only");
            rejected(c, "campaign-ledger-no-cascade", "delete from donation_campaigns where id=(select min(campaign_id) from donations)",
                    "23503", "fk_donation_campaign");
            rejected(c, "fractional-refund", "insert into donation_refund_requests "
                    + "(id,created_at,updated_at,donation_id,version,requested_amount,approved_amount,completed_amount,released_amount,status) "
                    + "values (1000000,now(),now(),(select min(id) from donations),0,1.001,0,0,0,'REQUESTED')",
                    "23514", "ck_donation_refund_amounts");
            rejected(c, "immutable-notice-provenance", "update donation_notices set kind=kind",
                    "23514", "ck_donation_notice_immutable");
            rejected(c, "notice-source-dedup", "insert into notifications(id,created_at,updated_at,user_id,title,type,status) "
                    + "select -9000000,now(),now(),recipient_id,'Synthetic','DONATION_UPDATE','SENT' from donation_notices order by id limit 1;"
                    + "insert into donation_notices(id,created_at,updated_at,donation_id,recipient_id,notification_id,source_key,kind,owner_only) "
                    + "select -9000000,now(),now(),donation_id,recipient_id,-9000000,source_key,kind,owner_only from donation_notices order by id limit 1",
                    "23505", "uk_donation_notice_source");
            if ("true".equals(System.getenv("WEBSITE_HTTP_E2E"))) {
                require(number(c, "select count(*) from clan_websites") == 4
                        && number(c, "select count(*) from website_access_grants") >= 4, "Website backup rows missing");
                rejected(c, "website-grant-digest", "insert into website_access_grants "
                        + "(id,website_id,access_code_id,token_digest,issued_at,expires_at,audience_epoch,access_epoch) "
                        + "select -9100000,website_id,access_code_id,token_digest,issued_at,expires_at,audience_epoch,access_epoch "
                        + "from website_access_grants order by id limit 1", "23505", "uk_website_grants_digest");
                rejected(c, "website-grant-code-scope", "update website_access_grants g set website_id="
                        + "(select min(w.id) from clan_websites w where w.id<>g.website_id) where g.id="
                        + "(select min(id) from website_access_grants)", "23503", "fk_website_grants_code_scope");
                rejected(c, "website-code-identity", "update access_codes set max_uses=max_uses+1 where id="
                        + "(select min(id) from access_codes where trusted_issuance)", "23514", "ck_website_code_identity");
                rejected(c, "website-deleted-slug", "update posts p set slug=(select p2.slug from posts p2 "
                        + "where p2.website_id=p.website_id and p2.id<>p.id order by p2.id limit 1) where p.status='DELETED'",
                        "23505", "uk_posts_website_slug");
                Files.writeString(output.resolve("website-constraint-summary.json"), "{\"nativeConstraintProbes\":4,\"failures\":0}", StandardCharsets.UTF_8);
            }
            require(expected.equals(fingerprint(c)), "Constraint probes changed restored data");
        }
        Files.writeString(output.resolve("backup-summary.json"), new ObjectMapper().writeValueAsString(Map.of(
                "tablesFingerprinted", expected.tables().size(), "sequencesFingerprinted", expected.sequences().size(),
                "nativeConstraintProbes", 10, "failures", 0, "mockProofMetadataOnly", true)), StandardCharsets.UTF_8);
    }

    void assertRestoredAfterWebsiteReads(DataSource restored) throws Exception {
        try (Connection c = restored.getConnection()) {
            Fingerprint actual = fingerprint(c);
            Map<String, String> before = new LinkedHashMap<>(expected.tables());
            Map<String, String> after = new LinkedHashMap<>(actual.tables());
            require(before.remove("website_access_budgets") != null && after.remove("website_access_budgets") != null,
                    "Limiter table absent");
            require(before.equals(after) && expected.sequences().equals(actual.sequences())
                    && expected.schema().equals(actual.schema()), "Restore reads changed non-budget rows or schema");
            require(number(c, "select count(*) from website_access_budgets") == 129
                    && number(c, "select count(*) from website_access_budgets where id not between 0 and 128 "
                    + "or attempts not between 0 and 500") == 0, "Restored limiter is unbounded");
            financialInvariants(c);
            System.out.println("WEBSITE RESTORE PASS: only bounded committed limiter counters changed after guest reads");
        }
    }

    private void financialInvariants(Connection c) throws SQLException {
        boolean fresh = "true".equals(System.getenv("DB_BASELINE_VERIFY"));
        require(number(c, "select count(*) from flyway_schema_history") == (fresh ? 7 : 10), "Unexpected migration lineage size");
        require(fresh ? number(c, "select count(*) from flyway_schema_history where success and version='1' and type='SQL' "
                + "and script='" + FreshPostgresMigrationStrategy.SCRIPT + "'") == 1
                    && number(c, "select count(*) from flyway_schema_history where success and version='2' and type='SQL' "
                    + "and script='V2__clan_website_foundation.sql'") == 1
                    && number(c, "select count(*) from flyway_schema_history where success and version='3' and type='SQL' "
                    + "and script='V3__clan_website_posts.sql'") == 1
                    && number(c, "select count(*) from flyway_schema_history where success and version='4' and type='SQL' "
                    + "and script='V4__clan_website_sharing.sql'") == 1
                    && number(c, "select count(*) from flyway_schema_history where success and version='5' and type='SQL' "
                    + "and script='V5__report_foundation.sql'") == 1
                    && number(c, "select count(*) from flyway_schema_history where success and version='6' and type='SQL' "
                    + "and script='V6__report_quota_foundation.sql'") == 1
                    && number(c, "select count(*) from flyway_schema_history where success and version='7' and type='SQL' "
                    + "and script='V7__duplicate_review_workflow.sql'") == 1
                : number(c, "select count(*) from flyway_schema_history where success and version in ('1','2','3','4','5','6','7','8','9','10')") == 10
                    && number(c, "select count(*) from flyway_schema_history where success and version='9' and type='SQL' "
                    + "and script='V9__report_quota_foundation.sql'") == 1
                    && number(c, "select count(*) from flyway_schema_history where success and version='10' and type='SQL' "
                    + "and script='V10__duplicate_review_workflow.sql'") == 1,
                "Expected fresh or legacy migration lineage missing");
        require(number(c, "select count(*) from pg_constraint where connamespace='public'::regnamespace and not convalidated") == 0,
                "Unvalidated constraint");
        require(number(c, "select count(*) from pg_constraint where conname in ('uk_donation_bank_transaction','fk_entry_proof_scope',"
                + "'fk_entry_bank_scope','fk_entry_parent_scope','fk_proof_upload_binding','ck_donation_refund_amounts') and convalidated") == 6,
                "Required native financial constraints missing");
        require(number(c, "select count(*) from donations") == 6 && number(c, "select count(*) from donation_bank_transactions") == 6,
                "Synthetic financial rows incomplete");
        require(number(c, "select count(*) from donation_commands") == number(c, "select count(*) from donation_financial_entries"),
                "Command/journal count differs");
        require(number(c, "select count(*) from donation_commands where result_version<0 or length(request_digest)<>64") == 0,
                "Command provenance incomplete");
        require(number(c, "select count(*) from donation_proof_uploads where state<>'VERIFIED' or proof_id is null") == 0,
                "Mock finalized proof/ticket binding missing");
        require(number(c, "select count(*) from donation_proofs") == number(c, "select count(*) from donation_proof_uploads"),
                "Proof/ticket counts differ");
        require(number(c, "select count(*) from donations where confirmed_amount<refunded_amount+reserved_refund_amount+allocated_amount") == 0,
                "Overcommitted money");
        require(number(c, "select sum(confirmed_amount) from donations") == 320
                && number(c, "select sum(refunded_amount) from donations") == 100
                && number(c, "select sum(allocated_amount) from donations") == 60,
                "Synthetic totals differ");
        require(number(c, "select count(*) from donation_refund_requests where status='PARTIALLY_RELEASED' and completed_amount=30 and released_amount=50") == 1
                && number(c, "select count(*) from donation_refund_requests where status='COMPLETED' and completed_amount=70") == 1,
                "Partial/full refund history absent");
        require(number(c, "select count(*) from donation_financial_entries where self_reviewed and kind='CONFIRM_RECEIPT'") == 1,
                "Self review not recorded");
    }

    private Fingerprint fingerprint(Connection c) throws SQLException {
        try (var s = c.createStatement()) {
            s.execute("set time zone 'UTC'");
        }
        Map<String, String> tables = new LinkedHashMap<>();
        Map<String, String> sequences = new LinkedHashMap<>();
        for (String table : strings(c, "select tablename from pg_tables where schemaname='public' order by tablename")) {
            String name = quote(table);
            tables.put(table, scalar(c, "select count(*)||':'||coalesce(md5(string_agg(row_to_json(t)::text,E'\\n' "
                    + "order by row_to_json(t)::text collate \"C\")),'EMPTY') from public." + name + " t"));
        }
        for (String sequence : strings(c, "select sequencename from pg_sequences where schemaname='public' order by sequencename")) {
            sequences.put(sequence, scalar(c, "select last_value||':'||is_called from public." + quote(sequence)));
        }
        List<String> schema = new ArrayList<>();
        schema.addAll(canonicalConstraintsAndIndexes(c));
        schema.addAll(strings(c, "select pg_get_triggerdef(t.oid) from pg_trigger t join pg_class c on c.oid=t.tgrelid "
                + "where c.relnamespace='public'::regnamespace and not t.tgisinternal order by c.relname,t.tgname"));
        schema.addAll(strings(c, "select pg_get_functiondef(oid) from pg_proc where pronamespace='public'::regnamespace order by proname,oid::regprocedure::text"));
        schema.addAll(strings(c, "select table_name||':'||column_name||':'||ordinal_position||':'||data_type||':'||is_nullable||':'||coalesce(column_default,'') "
                + "||':'||coalesce(character_maximum_length::text,'')||':'||coalesce(numeric_precision::text,'')"
                + "||':'||coalesce(numeric_scale::text,'')||':'||coalesce(datetime_precision::text,'')||':'||udt_name"
                + "||':'||coalesce(collation_name,'')||':'||is_identity||':'||is_generated||':'||coalesce(generation_expression,'') "
                + "from information_schema.columns where table_schema='public' order by table_name,ordinal_position"));
        schema.addAll(strings(c, "select sequencename||':'||start_value||':'||min_value||':'||max_value||':'||increment_by||':'||cycle||':'||cache_size "
                + "from pg_sequences where schemaname='public' order by sequencename"));
        return new Fingerprint(Map.copyOf(tables), Map.copyOf(sequences), List.copyOf(schema));
    }

    public static List<String> schemaFingerprint(DataSource source) throws SQLException {
        try (Connection c = source.getConnection()) {
            return new DonationBackupVerification(source, Path.of(".")).fingerprint(c).schema();
        }
    }

    public static Object databaseFingerprint(DataSource source) throws SQLException {
        try (Connection c = source.getConnection()) {
            return new DonationBackupVerification(source, Path.of(".")).fingerprint(c);
        }
    }

    private List<String> canonicalConstraintsAndIndexes(Connection c) throws SQLException {
        List<String> schema = new ArrayList<>();
        for (String table : strings(c, "select tablename from pg_tables where schemaname='public' order by tablename")) {
            String temporary = "vl_donation_catalog_" + UUID.randomUUID().toString().replace("-", "");
            try (var s = c.createStatement()) {
                s.execute("create temp table " + quote(temporary) + " (like public." + quote(table) + ")");
            }
            try {
                // pg_dump/reparse can move varchar-array casts without changing meaning. Ask the
                // PostgreSQL parser to canonicalize BOTH CHECKs/predicates; never strip casts/text.
                String constraints = "select co.conname,co.contype::text,co.convalidated,pg_get_constraintdef(co.oid) "
                        + "from pg_constraint co join pg_class cl on cl.oid=co.conrelid "
                        + "where cl.relnamespace='public'::regnamespace and cl.relname=? order by co.conname";
                try (var query = c.prepareStatement(constraints)) {
                    query.setString(1, table);
                    try (var rows = query.executeQuery()) {
                        while (rows.next()) {
                            String definition = rows.getString(4);
                            if ("c".equals(rows.getString(2))) {
                                definition = canonicalCheck(c, temporary, definition);
                            }
                            schema.add(table + ":" + rows.getString(1) + ":" + rows.getString(2) + ":" + rows.getBoolean(3) + ":" + definition);
                        }
                    }
                }
                String indexes = "select ix.relname,am.amname,i.indisunique,i.indnullsnotdistinct,i.indisvalid,i.indisready,"
                        + "i.indnkeyatts,i.indnatts,coalesce(array_to_string(ix.reloptions,','),''),coalesce(ts.spcname,''),"
                        + "(select string_agg(pg_get_indexdef(i.indexrelid,k,false),',' order by k) "
                        + "from generate_series(1,i.indnatts) k),pg_get_expr(i.indpred,i.indrelid,false) "
                        + "from pg_index i join pg_class cl on cl.oid=i.indrelid join pg_class ix on ix.oid=i.indexrelid "
                        + "join pg_am am on am.oid=ix.relam left join pg_tablespace ts on ts.oid=ix.reltablespace "
                        + "where cl.relnamespace='public'::regnamespace and cl.relname=? order by ix.relname";
                try (var query = c.prepareStatement(indexes)) {
                    query.setString(1, table);
                    try (var rows = query.executeQuery()) {
                        while (rows.next()) {
                            List<String> fields = new ArrayList<>(List.of(table));
                            for (int column = 1; column <= 11; column++) {
                                fields.add(rows.getString(column));
                            }
                            String predicate = rows.getString(12);
                            fields.add(predicate == null ? "NO_PREDICATE" : canonicalCheck(c, temporary, "check (" + predicate + ")"));
                            schema.add(String.join(":", fields));
                        }
                    }
                }
            } finally {
                try (var s = c.createStatement()) {
                    s.execute("drop table pg_temp." + quote(temporary));
                }
            }
        }
        return schema;
    }

    private String canonicalCheck(Connection c, String temporary, String definition) throws SQLException {
        try (var s = c.createStatement()) {
            s.execute("alter table pg_temp." + quote(temporary) + " add constraint vl_donation_compare " + definition);
        }
        try {
            try (var query = c.prepareStatement("select pg_get_constraintdef(oid) from pg_constraint "
                    + "where conrelid=?::regclass and conname='vl_donation_compare'")) {
                query.setString(1, "pg_temp." + temporary);
                try (var rows = query.executeQuery()) {
                    require(rows.next(), "Canonical CHECK missing");
                    return rows.getString(1);
                }
            }
        } finally {
            try (var s = c.createStatement()) {
                s.execute("alter table pg_temp." + quote(temporary) + " drop constraint vl_donation_compare");
            }
        }
    }

    private void rejected(Connection c, String label, String sql, String state, String constraint) throws SQLException {
        c.setAutoCommit(false);
        boolean matched = false;
        try (var s = c.createStatement()) {
            s.executeUpdate(sql);
        } catch (PSQLException error) {
            matched = state.equals(error.getSQLState()) && error.getServerErrorMessage() != null
                    && constraint.equals(error.getServerErrorMessage().getConstraint());
        } finally {
            c.rollback();
            c.setAutoCommit(true);
        }
        require(matched, "Restored native constraint probe failed: " + label);
        System.out.println("RESTORE SQL | " + label + " | SQLSTATE=" + state + " constraint=" + constraint + " | PASS");
    }

    private void pg(Path bin, String tool, List<String> args) throws Exception {
        List<String> command = new ArrayList<>();
        command.add(bin.resolve(tool + ".exe").toString());
        command.addAll(args);
        Path log = output.resolve(tool + "-" + (tool.equals("pg_restore") ? args.contains("--list") ? "list" : "restore" : "run") + ".log");
        Process process = new ProcessBuilder(command).redirectErrorStream(true).redirectOutput(log.toFile()).start();
        try {
            require(process.waitFor(60, TimeUnit.SECONDS) && process.exitValue() == 0, "Owned PostgreSQL tool failed: " + tool);
        } finally {
            if (process.isAlive()) {
                process.destroyForcibly();
                process.waitFor(5, TimeUnit.SECONDS);
            }
        }
    }

    private static List<String> concat(List<String> first, List<String> second) {
        List<String> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    private static String quote(String name) {
        require(name.matches("[a-z_][a-z0-9_]*"), "Unexpected database identifier");
        return '"' + name + '"';
    }

    private static List<String> strings(Connection c, String sql) throws SQLException {
        List<String> result = new ArrayList<>();
        try (var s = c.createStatement(); var rows = s.executeQuery(sql)) {
            while (rows.next()) {
                result.add(rows.getString(1));
            }
        }
        return result;
    }

    private static String scalar(Connection c, String sql) throws SQLException {
        List<String> result = strings(c, sql);
        require(result.size() == 1 && result.get(0) != null, "Scalar query failed");
        return result.get(0);
    }

    private static long number(Connection c, String sql) throws SQLException {
        return Long.parseLong(scalar(c, sql));
    }

    private record Fingerprint(Map<String, String> tables, Map<String, String> sequences, List<String> schema) { }
}
