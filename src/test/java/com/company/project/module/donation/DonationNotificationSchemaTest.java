package com.company.project.module.donation;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import javax.sql.DataSource;
import org.springframework.beans.factory.annotation.Autowired;
import java.sql.Connection;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

@Tag("postgres-concurrency")
class DonationNotificationSchemaTest extends DonationFinancialFixture {
    @Autowired private DataSource source;

    @Test
    void sourceDedupUniqueRejectsBypassInsert() throws Exception {
        pending(reader, campaign(), 100);
        try (Connection c = source.getConnection()) {
            c.setAutoCommit(false);
            try {
                c.createStatement().executeUpdate("insert into notifications(id,created_at,updated_at,user_id,title,type,status) "
                        + "values(-9000001,now(),now()," + owner.getId() + ",'Synthetic','DONATION_UPDATE','SENT')");
                rejected(c, "insert into donation_notices(id,created_at,updated_at,donation_id,entry_id,recipient_id,notification_id,source_key,kind,owner_only) "
                        + "select -9000001,now(),now(),donation_id,null,recipient_id,-9000001,source_key,kind,owner_only "
                        + "from donation_notices where recipient_id=" + owner.getId() + " order by id limit 1",
                        "23505", "uk_donation_notice_source");
            } finally {
                c.rollback();
            }
        }
    }

    @Test
    void compositeRecipientFkRejectsNotificationBoundToAnotherUser() throws Exception {
        pending(reader, campaign(), 100);
        try (Connection c = source.getConnection()) {
            c.setAutoCommit(false);
            try {
                c.createStatement().executeUpdate("insert into notifications(id,created_at,updated_at,user_id,title,type,status) "
                        + "values(-9000002,now(),now()," + reader.getId() + ",'Synthetic','DONATION_UPDATE','SENT')");
                rejected(c, "insert into donation_notices(id,created_at,updated_at,donation_id,recipient_id,notification_id,source_key,kind,owner_only) "
                        + "select -9000002,now(),now(),donation_id,recipient_id,-9000002,'TEST_ONLY_RECIPIENT','CREATE_DONATION',true "
                        + "from donation_notices where recipient_id=" + owner.getId() + " order by id limit 1",
                        "23503", "fk_donation_notice_notification_recipient");
            } finally {
                c.rollback();
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"update donation_notices set kind=kind", "delete from donation_notices"})
    void provenanceCannotBeReassignedOrDeleted(String sql) throws Exception {
        pending(reader, campaign(), 100);
        try (Connection c = source.getConnection()) {
            c.setAutoCommit(false);
            try {
                rejected(c, sql, "23514", "ck_donation_notice_immutable");
            } finally {
                c.rollback();
            }
        }
    }

    private void rejected(Connection c, String sql, String state, String constraint) {
        SQLException failure = assertThrows(SQLException.class, () -> c.createStatement().executeUpdate(sql));
        assertThat(failure.getSQLState()).isEqualTo(state);
        assertThat(failure instanceof PSQLException).isTrue();
        assertThat(((PSQLException) failure).getServerErrorMessage().getConstraint()).isEqualTo(constraint);
    }
}
