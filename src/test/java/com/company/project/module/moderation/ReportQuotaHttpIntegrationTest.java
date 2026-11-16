package com.company.project.module.moderation;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.moderation.support.ReportQuotaAdmission;
import com.company.project.module.moderation.support.ReportQuotaPolicy;
import com.company.project.module.moderation.support.ReportQuotaLedger;
import com.company.project.module.moderation.mapper.ReportMapper;
import com.company.project.module.moderation.entity.Report;
import com.company.project.module.moderation.enums.ReportReviewAvailability;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.http.MediaType;
import org.springframework.test.util.AopTestUtils;

import java.nio.file.Path;
import java.sql.DriverManager;
import java.sql.Timestamp;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.reset;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

/** Actual JWT chain, domain transactions and commit outcomes; all providers are mocked. */
@Import(SyntheticReportQuotaConfiguration.class)
class ReportQuotaHttpIntegrationTest extends ReportIntegrationFixture {
    @SpyBean private JdbcTemplate jdbc;
    @Autowired private SyntheticReportQuotaConfiguration.SyntheticQuotaPolicy quotaPolicy;
    @SpyBean private ReportQuotaLedger ledger;
    @SpyBean private ReportMapper mapper;

    @BeforeAll
    static void noUnownedNativeDatabase() throws Exception {
        String url = System.getenv("DB_URL");
        if (url != null && url.startsWith("jdbc:postgresql:")) {
            assertThat(url).matches("jdbc:postgresql://127\\.0\\.0\\.1:15442/donation01f_[a-f0-9]{32}_(focused|full|fresh_full)");
            assertThat(System.getenv("DB_USER")).isEqualTo("vl_donation01f");
            Path root = Path.of(System.getenv("DONATION01F_OUTPUT")).toRealPath();
            assertThat(root.startsWith(Path.of(System.getenv("TEMP")).toRealPath())).isTrue();
            try (var connection = DriverManager.getConnection(url, "vl_donation01f", "");
                    var statement = connection.createStatement(); var row = statement.executeQuery("show data_directory")) {
                assertThat(connection.getMetaData().getDatabaseMajorVersion()).isEqualTo(16);
                assertThat(row.next()).isTrue();
                assertThat(Path.of(row.getString(1)).toRealPath()).isEqualTo(root.resolve("pgdata").toRealPath());
            }
        }
    }

    @Test
    void stagedAuthenticationOpenCapReplayAndValidationAccounting() throws Exception {
        createH2DecisionTablesOnly();
        var state = jdbc.queryForMap("select scope_epoch,initialized_at from report_quota_states where id=1");
        UUID epoch = UUID.fromString(state.get("scope_epoch").toString());
        var initialized = jdbc.queryForObject("select initialized_at from report_quota_states where id=1", Timestamp.class).toInstant();
        var coverage = jdbc.queryForObject("select coverage_started_at from report_quota_states where id=1", Timestamp.class);
        var start = coverage == null ? initialized : coverage.toInstant();
        jdbc.update("update report_quota_states set mode='TEST_ONLY',profile_id=?,profile_fingerprint=?,coverage_started_at=? where id=1",
                ReportQuotaAdmission.PROFILE, "a".repeat(64), Timestamp.from(start));
        quotaPolicy.binding = new ReportQuotaPolicy.Scope(epoch, UUID.randomUUID(), "a".repeat(64), start, start);
        try {
            assertThat(mvc.perform(get("/api/v1/reports/me")).andReturn().getResponse().getStatus()).isEqualTo(401);
            assertThat(mvc.perform(get("/api/v1/reports/me").header("Authorization", "Bearer synthetic-invalid"))
                    .andReturn().getResponse().getStatus()).isEqualTo(401);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_buckets where kind like 'USER_%'", Long.class)).isZero();
            send(reader, "GET", "/api/v1/reports/me", null, 200);
            Map<String, Object> first = createBody(memberTarget());
            long id = submitWithFailureContext(reader, first);
            for (int i = 0; i < 2; i++) {
                submit(reader, createBody(target(newMember(tree, "Synthetic quota member"))));
            }
            error(reader, "POST", reportBase, createBody(target(newMember(tree, "Synthetic fourth member"))),
                    429, "REPORT_QUOTA_EXCEEDED");
            send(reader, "POST", reportBase, first, 200);
            assertThat(reportCount()).isEqualTo(3);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_charges where actor_id=? and clan_id=?", Long.class,
                    reader.getId(), clan.getId())).isEqualTo(3);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_charges where report_id=?", Long.class, id)).isEqualTo(1);
            int limited = mvc.perform(post(reportBase).header("Authorization", bearer(reader))
                    .contentType(MediaType.APPLICATION_JSON).content("{malformed"))
                    .andReturn().getResponse().getStatus();
            assertThat(limited).isEqualTo(429);

            User other = newUser();
            membership(other, clan, MembershipStatus.ACTIVE);
            int invalid = mvc.perform(post(reportBase).header("Authorization", bearer(other))
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andReturn().getResponse().getStatus();
            assertThat(invalid).isEqualTo(400);
            reportPolicy.intake = false;
            error(other, "POST", reportBase, createBody(memberTarget()), 503, "REPORT_POLICY_UNAVAILABLE");
            assertThat(jdbc.queryForObject("select credit_units from report_quota_buckets where kind='USER_WRITE' and subject_id=?",
                    Long.class, other.getId())).isLessThan(4 * 60_000_000L);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_charges where actor_id=?", Long.class, other.getId())).isZero();
            reportPolicy.intake = true;
            Map<String, Object> retry = createBody(memberTarget());
            var targetLedger = AopTestUtils.<ReportQuotaLedger>getUltimateTargetObject(ledger);
            doAnswer(call -> {
                call.callRealMethod();
                throw new IllegalStateException("Synthetic failure after charge");
            }).when(targetLedger).append(anyLong(), anyLong(), anyLong(), any());
            error(other, "POST", reportBase, retry, 500, "REPORT_INTERNAL_ERROR");
            assertThat(jdbc.queryForObject("select count(*) from report_quota_charges where actor_id=?", Long.class, other.getId())).isZero();
            assertThat(jdbc.queryForObject("select credit_units from report_quota_buckets where kind='USER_WRITE' and subject_id=?",
                    Long.class, other.getId())).isLessThan(3 * 60_000_000L);
            reset(targetLedger);
            submit(other, retry);

            User responseCaller = newUser();
            membership(responseCaller, clan, MembershipStatus.ACTIVE);
            Map<String, Object> responseRetry = createBody(memberTarget());
            doThrow(new IllegalStateException("Synthetic post-commit response failure")).when(mapper)
                    .receipt(any(Report.class), any(ReportReviewAvailability.class));
            error(responseCaller, "POST", reportBase, responseRetry, 500, "REPORT_INTERNAL_ERROR");
            assertThat(jdbc.queryForObject("select count(*) from report_quota_charges where actor_id=?", Long.class, responseCaller.getId())).isEqualTo(1);
            reset(mapper);
            send(responseCaller, "POST", reportBase, responseRetry, 200);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_charges where actor_id=?", Long.class, responseCaller.getId())).isEqualTo(1);
            assertThat(jdbc.queryForObject("select count(*) from report_quota_permits", Long.class)).isZero();
            jdbc.update("update report_quota_states set mode='CLOSED' where id=1");
            error(reader, "GET", "/api/v1/reports/me", null, 503, "REPORT_STORE_UNAVAILABLE");
        } finally {
            quotaPolicy.binding = null;
            jdbc.update("update report_quota_states set mode='CLOSED' where id=1");
        }
    }

    private Map<String, Object> target(FamilyMember value) {
        return Map.of("type", "FAMILY_MEMBER", "treeId", tree.getId(), "memberId", value.getId());
    }

    private long submitWithFailureContext(User caller, Map<String, Object> body) throws Exception {
        var result = mvc.perform(post(reportBase).header("Authorization", bearer(caller))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body))).andReturn();
        // The production handler correctly hides exception details. Preserve them only in this synthetic test's assertion.
        assertThat(result.getResponse().getStatus()).as("HTTP POST report; resolved exception=%s",
                result.getResolvedException()).isEqualTo(201);
        var response = json.readTree(result.getResponse().getContentAsString());
        assertThat(response.path("status").asInt()).isEqualTo(201);
        return response.at("/data/id").longValue();
    }

    private void createH2DecisionTablesOnly() {
        String vendor = jdbc.execute((ConnectionCallback<String>) connection ->
                connection.getMetaData().getDatabaseProductName());
        if ("H2".equals(vendor)) {
            // The synthetic H2 admission and ledger must share the same microsecond JVM clock.
            // H2 CURRENT_TIMESTAMP is transaction-start time rounded to database precision; it can
            // otherwise be ahead of the ledger's truncated Instant within one Windows clock tick.
            doAnswer(call -> Timestamp.from(Instant.now().truncatedTo(ChronoUnit.MICROS))).when(jdbc)
                    .queryForObject(eq("select current_timestamp"), eq(Timestamp.class));
            jdbc.execute("create table if not exists report_quota_buckets(kind varchar,subject_id bigint,credit_units bigint,"
                    + "refilled_at timestamp with time zone,last_attempt_at timestamp with time zone,primary key(kind,subject_id))");
            jdbc.execute("create table if not exists report_quota_permits(permit_id uuid primary key,instance_id uuid,actor_id bigint,"
                    + "admitted_at timestamp with time zone,route_group varchar)");
        }
    }
}
