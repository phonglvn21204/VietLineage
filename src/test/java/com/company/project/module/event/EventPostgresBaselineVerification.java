package com.company.project.module.event;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** Opt-in cold-start gate; does not execute schema rehearsal or repair history. */
class EventPostgresBaselineVerification {
    @Test
    void freshV1ProvidesEventConstraintsWithoutRehearsal() throws Exception {
        String url = System.getenv().getOrDefault("DB_URL", "");
        assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15436/genealogy_event01b_[a-z0-9_]+$");
        String user = System.getenv("DB_USER");
        String password = System.getenv("DB_PASS");
        try (Connection connection = DriverManager.getConnection(url, user, password)) {
            assertThat(connection.getMetaData().getDatabaseProductName()).isEqualTo("PostgreSQL");
            assertThat(connection.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
            assertThat(scalar(connection, "select count(*) from information_schema.tables "
                    + "where table_schema='public'")).isEqualTo(0);
            Flyway flyway = Flyway.configure().dataSource(url, user, password).load();
            assertThat(flyway.migrate().migrationsExecuted).isEqualTo(1);
            flyway.validate();
            assertThat(scalar(connection, "select count(*) from flyway_schema_history where success"))
                    .isEqualTo(1);
            try (Statement statement = connection.createStatement()) {
                statement.execute(Files.readString(Path.of("src/test/resources/event/legacy-v1-fixture.sql")));
            }
            new EventPostgresUpgradeVerification().assertConstraints(connection);
            assertThat(scalar(connection, "select count(*) from pg_constraint "
                    + "where conrelid='events'::regclass and conname like 'ck_events_%' and convalidated"))
                    .isEqualTo(4);
            assertThat(scalar(connection, "select count(*) from pg_constraint "
                    + "where (conrelid='events'::regclass or confrelid='events'::regclass) and not convalidated"))
                    .isZero();
            assertReminderConstraints(connection);
            assertMediaConstraints(connection);
            assertThat(flyway.migrate().migrationsExecuted).isZero();
            flyway.validate();
        }
    }

    private void assertReminderConstraints(Connection connection) throws Exception {
        assertThat(scalar(connection, "select count(*) from pg_constraint where conrelid='event_reminder_jobs'::regclass "
                + "and conname in ('uk_event_reminder_rule_recipient','uk_event_reminder_notification',"
                + "'fk_event_reminder_rule','fk_event_reminder_recipient','fk_event_reminder_notification',"
                + "'ck_event_reminder_state') and convalidated")).isEqualTo(6);
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            statement.executeUpdate("update events set occurrence_key='synthetic-occurrence',occurrence_year=2026,"
                    + "occurrence_leap_month=false where id=9000003");
            violation(connection, "update events set occurrence_key='synthetic-occurrence',occurrence_year=2026,"
                    + "occurrence_leap_month=false where id=9000002", "23505", "uk_events_occurrence_key");
            violation(connection, "update events set occurrence_year=null where id=9000003", "23514", "ck_event_occurrence_metadata");
            violation(connection, "update notification_rules set version=-1 where id=9000001", "23514", "ck_notification_rule_version");
            String insert = "insert into event_reminder_jobs (created_at,updated_at,rule_id,recipient_id,"
                    + "event_version,rule_version,due_at,available_at,status,attempts) "
                    + "values(now(),now(),9000001,9000001,0,0,now(),now(),'PENDING',0)";
            statement.executeUpdate(insert);
            violation(connection, insert, "23505", "uk_event_reminder_rule_recipient");
            violation(connection, "update event_reminder_jobs set recipient_id=9999999", "23503", "fk_event_reminder_recipient");
            violation(connection, "update event_reminder_jobs set status='SENT'", "23514", "ck_event_reminder_state");
            violation(connection, "update event_reminder_jobs set status='CLAIMED'", "23514", "ck_event_reminder_state");
            violation(connection, "update event_reminder_jobs set attempts=4", "23514", "ck_event_reminder_state");
            violation(connection, "delete from notification_rules where id=9000001", "23503", "fk_event_reminder_rule");
            String preference = "insert into notification_preferences(created_at,updated_at,user_id,event_type,channel,enabled) "
                    + "values(now(),now(),9000001,'OTHER','IN_APP',false)";
            statement.executeUpdate(preference);
            violation(connection, preference, "23505", "uk_notification_preferences_user_type_channel");
        } finally {
            connection.rollback();
            connection.setAutoCommit(true);
        }
        assertThat(scalar(connection, "select count(*) from event_reminder_jobs")).isZero();
    }

    private void assertMediaConstraints(Connection connection) throws Exception {
        assertThat(scalar(connection, "select count(*) from pg_constraint where conrelid='event_media_uploads'::regclass "
                + "and conname in ('uk_event_media_upload_source','uk_event_media_upload_sealed','uk_event_media_upload_asset',"
                + "'fk_event_media_upload_event','fk_event_media_upload_user','fk_event_media_upload_asset',"
                + "'ck_event_media_upload') and convalidated")).isEqualTo(7);
        connection.setAutoCommit(false);
        try (Statement statement = connection.createStatement()) {
            violation(connection, "insert into event_media(event_id,media_asset_id) values(9000001,9000001)",
                    "23505", "uk_event_media_pair");
            String insert = "insert into event_media_uploads(event_id,uploader_id,event_version,source_key,content_type,"
                    + "file_size,expires_at,status) values(9000002,9000001,0,'synthetic-pending','image/png',12,now(),'PENDING')";
            statement.executeUpdate(insert);
            violation(connection, insert, "23505", "uk_event_media_upload_source");
            violation(connection, "update event_media_uploads set file_size=20971521", "23514", "ck_event_media_upload");
            violation(connection, "update event_media_uploads set status='VERIFIED'", "23514", "ck_event_media_upload");
            violation(connection, "update event_media_uploads set status='VERIFYING'", "23514", "ck_event_media_upload");
            violation(connection, "update event_media_uploads set uploader_id=9999999", "23503", "fk_event_media_upload_user");
            statement.executeUpdate("update event_media_uploads set status='VERIFIED',sealed_key='synthetic-sealed',asset_id=9000001");
            violation(connection, "insert into event_media_uploads(event_id,uploader_id,event_version,source_key,content_type,"
                    + "file_size,expires_at,status,sealed_key,claim_token,lease_until) values(9000002,9000001,0,"
                    + "'second-pending','image/png',12,now(),'VERIFYING','synthetic-sealed','synthetic-claim',now())",
                    "23505", "uk_event_media_upload_sealed");
            violation(connection, "insert into event_media_uploads(event_id,uploader_id,event_version,source_key,content_type,"
                    + "file_size,expires_at,status,sealed_key,asset_id) values(9000002,9000001,0,"
                    + "'second-pending','image/png',12,now(),'VERIFIED','another-sealed',9000001)",
                    "23505", "uk_event_media_upload_asset");
            statement.executeUpdate("delete from events where id=9000002");
            assertThat(scalar(connection, "select count(*) from event_media_uploads")).isZero();
            assertThat(scalar(connection, "select count(*) from media_assets where id=9000001")).isEqualTo(1);
        } finally {
            connection.rollback();
            connection.setAutoCommit(true);
        }
    }

    private void violation(Connection connection, String sql, String state, String constraint) throws Exception {
        var savepoint = connection.setSavepoint();
        try (Statement statement = connection.createStatement()) {
            var failure = assertThrows(PSQLException.class, () -> statement.executeUpdate(sql));
            assertThat(failure.getSQLState()).isEqualTo(state);
            assertThat(failure.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
        } finally {
            connection.rollback(savepoint);
        }
    }

    private long scalar(Connection connection, String sql) throws Exception {
        try (Statement statement = connection.createStatement(); ResultSet result = statement.executeQuery(sql)) {
            assertThat(result.next()).isTrue();
            return result.getLong(1);
        }
    }
}
