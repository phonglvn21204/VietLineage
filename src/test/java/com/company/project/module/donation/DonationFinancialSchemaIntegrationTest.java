package com.company.project.module.donation;

import com.company.project.common.config.FreshPostgresMigrationStrategy;
import com.company.project.common.config.FreshPostgresUpgradeStrategy;
import com.company.project.support.MigrationHistoryAssertions;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import java.util.Arrays;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.sql.SQLException;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

@Tag("postgres-concurrency")
class DonationFinancialSchemaIntegrationTest extends DonationFinancialFixture {
    @Autowired private Environment environment;
    @Test
    void realPostgresAndVersionThreeHaveValidatedFinancialConstraintsWithoutCascade() throws Exception {
        assertThat(jdbc.queryForObject("select current_setting('server_version_num')::integer", Integer.class)).isBetween(160000, 169999);
        boolean fresh = Arrays.asList(environment.getActiveProfiles()).contains("postgres-fresh-upgrade");
        if (fresh) {
            boolean local = Arrays.asList(environment.getActiveProfiles()).contains(FreshPostgresUpgradeStrategy.LOCAL_PROFILE);
            MigrationHistoryAssertions.matchesSqlInventory(jdbc, FreshPostgresMigrationStrategy.LOCATION,
                    local ? FreshPostgresUpgradeStrategy.LOCAL_UPGRADE_LOCATION : FreshPostgresUpgradeStrategy.UPGRADE_LOCATION);
        } else {
            MigrationHistoryAssertions.matchesSqlInventory(jdbc, "classpath:db/migration");
        }
        if (fresh) {
            assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version='1' and type='SQL' and success and script=?",
                    Long.class, FreshPostgresMigrationStrategy.SCRIPT)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version='2' and type='SQL' and success and script=?",
                    Long.class, FreshPostgresUpgradeStrategy.SCRIPT)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version='3' and type='SQL' and success and script=?",
                    Long.class, FreshPostgresUpgradeStrategy.POST_SCRIPT)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version='4' and type='SQL' and success and script=?",
                    Long.class, FreshPostgresUpgradeStrategy.SHARING_SCRIPT)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version='5' and type='SQL' and success and script=?",
                    Long.class, FreshPostgresUpgradeStrategy.REPORT_SCRIPT)).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version='6' and type='SQL' and success and script=?",
                    Long.class, FreshPostgresUpgradeStrategy.REPORT_QUOTA_SCRIPT)).isEqualTo(1);
        } else {
            assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history where version in ('1','2','3','4','5','6','7','8','9') and success", Long.class)).isEqualTo(9);
        }
        assertThat(jdbc.queryForObject("select count(*) from pg_constraint where conname in ('uk_donation_bank_transaction',"
                + "'fk_entry_proof_scope','fk_entry_bank_scope','fk_entry_parent_scope','fk_proof_upload_binding',"
                + "'ck_donation_refund_amounts') and convalidated", Long.class)).isEqualTo(6);
        assertThat(jdbc.queryForObject("select count(*) from pg_constraint where conrelid in "
                + "('donation_financial_entries'::regclass,'donation_bank_transactions'::regclass,'donation_proofs'::regclass,"
                + "'donation_refund_requests'::regclass,'donation_proof_uploads'::regclass) and contype='f' and confdeltype='c'",
                Long.class)).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"donation_financial_entries", "donation_bank_transactions", "donation_proofs"})
    void databaseRejectsUpdateAndDeleteOfCompletedEvidence(String table) throws Exception {
        JsonNode d = received(100);
        Long id = d.path("id").asLong();
        rejected("23514", () -> jdbc.update("update " + table + " set updated_at=updated_at where donation_id=?", id));
        rejected("23514", () -> jdbc.update("delete from " + table + " where donation_id=?", id));
        assertThat(saved(d).getConfirmedAmount()).isEqualByComparingTo("100");
        assertThat(jdbc.queryForObject("select count(*) from " + table + " where donation_id=?", Long.class, id)).isPositive();
    }

    @Test
    void databaseUniqueRejectsDuplicateTransactionEvenWithoutJavaPrecheck() throws Exception {
        JsonNode d = received(100);
        rejected("23505", () -> jdbc.update("insert into donation_bank_transactions "
                + "(created_at,updated_at,donation_id,account_identity_id,recorded_by_id,direction,reference_namespace,reference_scope,reference_value,amount,bank_occurred_at) "
                + "select created_at,updated_at,donation_id,account_identity_id,recorded_by_id,direction,reference_namespace,reference_scope,reference_value,amount,bank_occurred_at "
                + "from donation_bank_transactions where donation_id=?", d.path("id").asLong()));
        assertThat(jdbc.queryForObject("select count(*) from donation_bank_transactions where donation_id=?", Long.class, d.path("id").asLong())).isEqualTo(1);
    }

    @Test
    void databaseRejectsCrossDonationParentAndFractionalRefundBypassingService() throws Exception {
        JsonNode a = received(100);
        JsonNode b = pending(reader, campaign(), 100);
        Long root = jdbc.queryForObject("select id from donation_financial_entries where donation_id=? and kind='CREATE_DONATION'",
                Long.class, a.path("id").asLong());
        rejected("23503", () -> jdbc.update("insert into donation_financial_entries "
                + "(created_at,updated_at,donation_id,actor_id,kind,result_version,self_reviewed,parent_entry_id) values (now(),now(),?,?,'REVIEW_ISSUE',1,false,?)",
                b.path("id").asLong(), owner.getId(), root));
        rejected("23514", () -> jdbc.update("insert into donation_refund_requests "
                + "(created_at,updated_at,donation_id,version,requested_amount,approved_amount,completed_amount,released_amount,status) "
                + "values (now(),now(),?,0,1.001,0,0,0,'REQUESTED')", a.path("id").asLong()));
        JsonNode ticket = api(reader, "POST", dp(b) + "/receipt-uploads",
                Map.of("expectedVersion", 0, "mime", "image/png", "sizeBytes", 100), 201);
        Long proof = jdbc.queryForObject("select id from donation_proofs where donation_id=?", Long.class, a.path("id").asLong());
        Long upload = ticket.path("ticketId").asLong();
        jdbc.update("update donation_proof_uploads set state='VERIFYING',claim_token='synthetic-token',"
                + "sealed_key='private/donation/sealed/synthetic',lease_until=now()+interval '90 seconds',version=version+1 where id=?", upload);
        rejected("23503", () -> jdbc.update("update donation_proof_uploads set state='VERIFIED',proof_id=?,version=version+1 where id=?", proof, upload));
        assertThat(saved(b).getVersion()).isZero();
    }

    private void rejected(String state, Runnable work) {
        Throwable thrown = catchThrowable(work::run);
        assertThat(thrown).isNotNull();
        Throwable cause = thrown;
        while (cause != null && !(cause instanceof SQLException)) {
            cause = cause.getCause();
        }
        assertThat(cause).isInstanceOf(SQLException.class);
        assertThat(((SQLException) cause).getSQLState()).isEqualTo(state);
    }
}
