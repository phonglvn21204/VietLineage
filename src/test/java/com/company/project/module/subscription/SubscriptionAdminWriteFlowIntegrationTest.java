package com.company.project.module.subscription;

import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.subscription.entity.Subscription;
import com.company.project.module.subscription.entity.SubscriptionProperty;
import com.company.project.module.subscription.repository.SubscriptionPlanRevisionRepository;
import com.company.project.module.subscription.repository.SubscriptionPropertyRepository;
import com.company.project.module.subscription.repository.SubscriptionRepository;
import com.company.project.module.subscription.repository.SubscriptionSettingsRevisionRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.fasterxml.jackson.databind.JsonNode;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

@SpringBootTest
@AutoConfigureMockMvc
class SubscriptionAdminWriteFlowIntegrationTest extends GenealogyTestFixture {
    private static final String PLANS = "/api/v1/admin/subscription-plans";
    private static final String SETTINGS = "/api/v1/admin/subscription-settings";
    @Autowired private AuditLogRepository audits;
    @Autowired private SubscriptionRepository plans;
    @Autowired private SubscriptionPropertyRepository properties;
    @Autowired private SubscriptionPlanRevisionRepository planHistory;
    @Autowired private SubscriptionSettingsRevisionRepository settingsHistory;
    private long settingsRevisionBaseline;

    @BeforeEach
    void collectBaselines() {
        settingsRevisionBaseline = settingsHistory.count();
    }

    @Test
    void writeSurfaceGuardsAnonymousUnprivilegedAndMeEndpoint() throws Exception {
        assertThat(bare(null, "POST", PLANS, validCreate("GUARD_" + suffix()))).isEqualTo(401);
        assertThat(bare(newUser(), "POST", PLANS, validCreate("GUARD_" + suffix()))).isEqualTo(403);
        User admin = platformAdmin();
        assertThat(raw(admin, "GET", "/api/v1/admin/me", null, 200).at("/data").asLong())
                .isEqualTo(admin.getId());
        assertThat(planUpdateAudits(admin)).isEmpty();
        assertThat(settingsUpdateAudits(admin)).isEmpty();
        assertThat(settingsHistory.count()).isEqualTo(settingsRevisionBaseline);
    }

    @Test
    void createPlanRecordsCatalogTermsPropertiesRevisionAndAudit() throws Exception {
        User admin = platformAdmin();
        String code = "CREATE_" + suffix();
        JsonNode created = raw(admin, "POST", PLANS, validCreate(code), 201).at("/data");
        long planId = created.path("id").asLong();
        assertThat(created.path("code").asText()).isEqualTo(code);
        assertThat(created.at("/version").asLong()).isEqualTo(0);
        assertThat(created.at("/terms/maxTrees").asInt()).isEqualTo(5);
        assertThat(created.at("/terms/maxMembers").asInt()).isEqualTo(8);
        assertThat(created.at("/terms/maxRetroRestorations").asInt()).isEqualTo(1);
        assertThat(created.at("/terms/saleEnabled").asBoolean()).isFalse();
        assertThat(created.path("validationErrors").size()).isZero();

        Map<String, String> saved = savedProperties(planId);
        assertThat(saved).containsEntry("MAX_TREES", "5").containsEntry("MAX_MEMBERS", "8")
                .containsEntry("MAX_RETRO_RESTORATIONS", "1");

        var revisions = planHistory.findByPlanId(planId,
                PageRequest.of(0, 10, Sort.by("id").descending())).getContent();
        assertThat(revisions).hasSize(1);
        assertThat(revisions.get(0).getVersion()).isZero();
        assertThat(revisions.get(0).getActorId()).isEqualTo(admin.getId());
        assertThat(revisions.get(0).getReasonCode()).isEqualTo("PLAN_LAUNCH");
        assertThat(revisions.get(0).getNote()).isEqualTo("Initial launch");
        assertThat(revisions.get(0).getSourceRevisionId()).isNull();
        assertThat(revisions.get(0).getMaxTrees()).isEqualTo(5);

        assertThat(raw(admin, "GET", PLANS + "/" + planId, null, 200).at("/data/terms/maxTrees").asInt())
                .isEqualTo(5);
        assertThat(raw(admin, "GET", PLANS, null, 200).toString()).contains(code);
        assertThat(planUpdateAudits(admin).stream()
                .anyMatch(row -> row.getEntityId().equals(planId))).isTrue();
        assertThat(planUpdateAudits(admin)).hasSize(1);
    }

    @Test
    void createPlanRejectsInvalidPayloadShapes() throws Exception {
        User admin = platformAdmin();
        String code = "REJECT_" + suffix();
        long planId = raw(admin, "POST", PLANS, validCreate(code), 201).at("/data/id").asLong();
        assertThat(errCode(admin, "POST", PLANS, validCreate(code), 409))
                .isEqualTo("SUBSCRIPTION_ORDER_STATE_CONFLICT");
        assertThat(bare(admin, "POST", PLANS, validCreate("FREE"))).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS, validCreate("lowercase"))).isEqualTo(400);
        assertThat(errCode(admin, "POST", PLANS, bodyWith(validCreate("VERSIONED"), "version", "0"), 400))
                .isEqualTo("SUBSCRIPTION_INVALID_REQUEST");
        assertThat(errCode(admin, "POST", PLANS,
                bodyWith(validCreate("SOURCED"), "sourceRevisionId", "1"), 400))
                .isEqualTo("SUBSCRIPTION_INVALID_REQUEST");
        assertThat(bare(admin, "POST", PLANS,
                validCreate("ZEROPRICE").replace("\"price\":12000", "\"price\":0"))).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("DECI").replace("\"price\":12000", "\"price\":12000.5"))).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("FOREIGN").replace("\"currency\":\"VND\"", "\"currency\":\"USD\"")))
                .isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("SHORTLIFE").replace("\"durationDays\":30", "\"durationDays\":0"))).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("NEGQUOTA").replace("\"maxTrees\":5", "\"maxTrees\":-1"))).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("BADREASON").replace("PLAN_LAUNCH", "bad"))).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("NOREASON").replace("\"reasonCode\":\"PLAN_LAUNCH\",", ""))).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("UNKNOWNKEY").replace("\"note\":\"Initial launch\"}", "\"unknownField\":1}")))
                .isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("DUPKEY").replace("\"note\":\"Initial launch\"}", "\"note\":\"A\",\"note\":\"B\"}")))
                .isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS,
                validCreate("CHEAPSALE").replace("\"price\":12000", "\"price\":4000")
                        .replace("\"saleEnabled\":false", "\"saleEnabled\":true"))).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS, "[1,2]")).isEqualTo(400);
        assertThat(bare(admin, "POST", PLANS, "not json")).isEqualTo(400);
        assertThat(planUpdateAudits(admin).stream()
                .allMatch(row -> row.getEntityId().equals(planId))).isTrue();
        assertThat(planUpdateAudits(admin)).hasSize(1);
    }

    @Test
    void updatePlanTracksVersionsRevisionsAndReplayGuard() throws Exception {
        User admin = platformAdmin();
        String code = "UPDATE_" + suffix();
        long planId = raw(admin, "POST", PLANS, validCreate(code), 201).at("/data/id").asLong();
        long firstRevisionId = planHistory.findByPlanId(planId,
                PageRequest.of(0, 50, Sort.by("id").descending())).getContent().get(0).getId();

        JsonNode renamed = raw(admin, "PATCH", PLANS + "/" + planId,
                planPatch(0, "Renamed plan", 5, 8, false), 200).at("/data");
        assertThat(renamed.at("/version").asLong()).isEqualTo(1);
        assertThat(renamed.at("/terms/name").asText()).isEqualTo("Renamed plan");

        JsonNode noop = raw(admin, "PATCH", PLANS + "/" + planId,
                planPatch(1, "Renamed plan", 5, 8, false), 200).at("/data");
        assertThat(noop.at("/version").asLong()).isEqualTo(1);
        assertThat(planRevisions(planId)).hasSize(2);

        assertThat(errCode(admin, "PATCH", PLANS + "/" + planId,
                planPatch(0, "Renamed plan", 5, 8, false), 409))
                .isEqualTo("SUBSCRIPTION_VERSION_CONFLICT");

        JsonNode quotaOnly = raw(admin, "PATCH", PLANS + "/" + planId,
                planPatch(1, "Renamed plan", 7, 8, false), 200).at("/data");
        assertThat(quotaOnly.at("/version").asLong()).isEqualTo(2);
        assertThat(quotaOnly.at("/terms/maxTrees").asInt()).isEqualTo(7);
        assertThat(savedProperties(planId).get("MAX_TREES")).isEqualTo("7");

        assertThat(errCode(admin, "PATCH", PLANS + "/" + planId,
                planPatch(2, "Initial plan", 5, 8, false)
                        .replace("\"reasonCode\":\"PLAN_LAUNCH\"",
                                "\"reasonCode\":\"PLAN_LAUNCH\",\"sourceRevisionId\":999999"), 400))
                .isEqualTo("SUBSCRIPTION_INVALID_REQUEST");
        JsonNode replay = raw(admin, "PATCH", PLANS + "/" + planId,
                planPatch(2, "Initial plan", 5, 8, false)
                        .replace("\"reasonCode\":\"PLAN_LAUNCH\"",
                                "\"reasonCode\":\"PLAN_LAUNCH\",\"sourceRevisionId\":" + firstRevisionId),
                200).at("/data");
        assertThat(replay.at("/version").asLong()).isEqualTo(3);
        assertThat(replay.at("/terms/maxTrees").asInt()).isEqualTo(5);

        assertThat(bare(admin, "PATCH", PLANS + "/" + planId,
                planPatch(3, "Renamed plan", 5, 8, false)
                        .replace(",\"saleEnabled\":false", ""))).isEqualTo(400);

        var finalRevisions = planRevisions(planId);
        assertThat(finalRevisions).hasSize(4);
        assertThat(finalRevisions.get(0).getVersion()).isEqualTo(3);
        assertThat(finalRevisions.get(0).getSourceRevisionId()).isEqualTo(firstRevisionId);
        assertThat(finalRevisions.get(3).getVersion()).isZero();
        assertThat(raw(admin, "GET", PLANS + "/" + planId + "/revisions", null, 200)
                .at("/data/totalElements").asLong()).isEqualTo(4);
        assertThat(bare(admin, "GET", PLANS + "/" + planId + "/revisions?size=0", null)).isEqualTo(400);
        assertThat(bare(admin, "GET", PLANS + "/" + planId + "/revisions?size=101", null)).isEqualTo(400);
    }

    @Test
    void previewPlanRequiresCurrentVersionAndBoundsLookupWindows() throws Exception {
        User admin = platformAdmin();
        String code = "PREVIEW_" + suffix();
        long planId = raw(admin, "POST", PLANS, validCreate(code), 201).at("/data/id").asLong();
        JsonNode preview = raw(admin, "POST", PLANS + "/" + planId + "/preview",
                planPatch(0, "Initial plan", 5, 8, false), 200).at("/data");
        assertThat(preview.at("/version").asLong()).isEqualTo(0);
        assertThat(preview.at("/affectedClans").asLong()).isEqualTo(0);
        assertThat(preview.at("/acknowledgementRequired").asBoolean()).isFalse();
        assertThat(preview.path("applicability").asText()).isEqualTo("FUTURE_ORDERS_ONLY");
        assertThat(errCode(admin, "POST", PLANS + "/" + planId + "/preview",
                planPatch(5, "Initial plan", 5, 8, false), 409))
                .isEqualTo("SUBSCRIPTION_VERSION_CONFLICT");
        assertThat(bare(admin, "GET", "/api/v1/admin/subscription-orders?from=1999-01-01T00:00:00", null))
                .isEqualTo(400);
        assertThat(bare(admin, "GET", "/api/v1/admin/subscription-orders?from=not-a-time", null)).isEqualTo(400);
        assertThat(bare(admin, "GET", "/api/v1/admin/subscription-orders?page=-1", null)).isEqualTo(400);
        assertThat(planUpdateAudits(admin)).hasSize(1);
    }

    @Test
    void settingsUpdateRecordsRevisionAndGuardsReduction() throws Exception {
        User admin = platformAdmin();
        JsonNode original = raw(admin, "GET", SETTINGS, null, 200).at("/data");
        long version = original.at("/version").asLong();
        try {
            JsonNode raised = raw(admin, "PATCH", SETTINGS,
                    settingsPatch(version, 100000, 200000, false), 200).at("/data");
            assertThat(raised.at("/version").asLong()).isEqualTo(version + 1);
            assertThat(raised.at("/terms/freeMaxTrees").asInt()).isEqualTo(100000);
            assertThat(settingsHistory.count()).isEqualTo(settingsRevisionBaseline + 1);

            JsonNode noop = raw(admin, "PATCH", SETTINGS,
                    settingsPatch(version + 1, 100000, 200000, false), 200).at("/data");
            assertThat(noop.at("/version").asLong()).isEqualTo(version + 1);
            assertThat(settingsHistory.count()).isEqualTo(settingsRevisionBaseline + 1);

            assertThat(errCode(admin, "PATCH", SETTINGS,
                    settingsPatch(version, 100000, 200000, false), 409))
                    .isEqualTo("SUBSCRIPTION_VERSION_CONFLICT");

            assertThat(errCode(admin, "PATCH", SETTINGS,
                    settingsPatch(version + 1, 0, 200000, false), 409))
                    .isEqualTo("SUBSCRIPTION_ORDER_STATE_CONFLICT");
            JsonNode acknowledged = raw(admin, "PATCH", SETTINGS,
                    settingsPatch(version + 1, 0, 200000, true), 200).at("/data");
            assertThat(acknowledged.at("/terms/freeMaxTrees").asInt()).isEqualTo(0);
            assertThat(settingsHistory.count()).isEqualTo(settingsRevisionBaseline + 2);

            JsonNode preview = raw(admin, "POST", SETTINGS + "/preview",
                    settingsPatch(version + 2, 0, 0, true), 200).at("/data");
            assertThat(preview.at("/acknowledgementRequired").asBoolean()).isTrue();
            // Preview scopes only clans without an active paid period; seed a
            // FREE-tier clan exceeding both reduced limits to observe it.
            com.company.project.module.familytree.entity.FamilyTree usageTree =
                    newTree(newClan(newUser()));
            newMember(usageTree, "Synthetic usage");
            newMember(usageTree, "Synthetic usage second");
            JsonNode recheck = raw(admin, "POST", SETTINGS + "/preview",
                    settingsPatch(version + 2, 0, 0, true), 200).at("/data");
            assertThat(recheck.at("/affectedClans").asLong()).isGreaterThanOrEqualTo(1);
            assertThat(preview.path("applicability").asText()).isEqualTo("FREE_AND_FUTURE_COMMANDS");

            var rows = settingsHistory.findAll(PageRequest.of(0, 1, Sort.by("id").descending())).getContent();
            assertThat(rows.get(0).getActorId()).isEqualTo(admin.getId());
            assertThat(rows.get(0).getReasonCode()).isEqualTo("QUOTA_TUNE");
            assertThat(rows.get(0).getFreeMaxTrees()).isZero();
            assertThat(settingsUpdateAudits(admin).stream()
                    .anyMatch(row -> row.getEntityId().equals(1L))).isTrue();
            assertThat(settingsUpdateAudits(admin)).hasSize(2);
        } finally {
            JsonNode current = raw(admin, "GET", SETTINGS, null, 200).at("/data");
            raw(admin, "PATCH", SETTINGS,
                    restorePatch(current.at("/version").asLong(), original.at("/terms")), 200);
            assertThat(raw(admin, "GET", SETTINGS, null, 200).at("/data/terms"))
                    .isEqualTo(original.at("/terms"));
        }
    }

    @Test
    void settingsRevisionsListAndSourceReplay() throws Exception {
        User admin = platformAdmin();
        JsonNode before = raw(admin, "GET", SETTINGS, null, 200).at("/data");
        long version = before.at("/version").asLong();
        try {
            JsonNode updated = raw(admin, "PATCH", SETTINGS,
                    settingsPatch(version, 100500, 200000, false), 200).at("/data");
            long newVersion = updated.at("/version").asLong();
            assertThat(settingsHistory.count()).isEqualTo(settingsRevisionBaseline + 1);
            JsonNode rows = raw(admin, "GET", "/api/v1/admin/subscription-settings/revisions", null, 200);
            assertThat(rows.at("/data/totalElements").asLong()).isEqualTo(settingsRevisionBaseline + 1);
            assertThat(rows.at("/data/content/0/version").asLong()).isEqualTo(newVersion);
            assertThat(rows.at("/data/content/0/actorId").asLong()).isEqualTo(admin.getId());
            assertThat(rows.at("/data/content/0/reasonCode").asText()).isEqualTo("QUOTA_TUNE");

            long revisionId = rows.at("/data/content/0/id").asLong();
            assertThat(bare(admin, "PATCH", SETTINGS,
                    settingsPatch(newVersion, 100500, 200000, false)
                            .replace("\"reasonCode\":\"QUOTA_TUNE\"",
                                    "\"reasonCode\":\"QUOTA_TUNE\",\"sourceRevisionId\":999999")))
                    .isEqualTo(400);
            JsonNode replay = raw(admin, "PATCH", SETTINGS,
                    settingsPatch(newVersion, 100500, 200000, false)
                            .replace("\"reasonCode\":\"QUOTA_TUNE\"",
                                    "\"reasonCode\":\"QUOTA_TUNE\",\"sourceRevisionId\":" + revisionId),
                    200).at("/data");
            assertThat(replay.at("/version").asLong()).isEqualTo(newVersion);
            assertThat(settingsHistory.count()).isEqualTo(settingsRevisionBaseline + 1);
        } finally {
            JsonNode current = raw(admin, "GET", SETTINGS, null, 200).at("/data");
            raw(admin, "PATCH", SETTINGS,
                    restorePatch(current.at("/version").asLong(), before.at("/terms")), 200);
            assertThat(raw(admin, "GET", SETTINGS, null, 200).at("/data/terms"))
                    .isEqualTo(before.at("/terms"));
        }
    }

    @Test
    void invalidLegacyCatalogPlanReportsWarningsWithoutTerms() throws Exception {
        User admin = platformAdmin();
        String code = "BROKEN_" + suffix();
        Subscription broken = plans.saveAndFlush(Subscription.builder()
                .code(code).name("Broken plan").price(new BigDecimal("12000"))
                .currency("VND").durationDays(30).saleEnabled(true).build());
        JsonNode detail = raw(admin, "GET", PLANS + "/" + broken.getId(), null, 200).at("/data");
        assertThat(detail.path("terms").isNull()).isTrue();
        assertThat(detail.path("validationErrors").size()).isEqualTo(1);
        assertThat(detail.path("validationErrors").get(0).asText()).isEqualTo("INVALID_PLAN_TERMS");
        assertThat(raw(admin, "GET", PLANS, null, 200).toString()).contains(code);
        assertThat(planRevisions(broken.getId())).isEmpty();
    }

    private java.util.List<AuditLog> planUpdateAudits(User admin) {
        return audits.findAll().stream()
                .filter(row -> "SUBSCRIPTION_PLAN_UPDATE".equals(row.getAction())
                        && row.getActor() != null && admin.getId().equals(row.getActor().getId()))
                .toList();
    }

    private java.util.List<AuditLog> settingsUpdateAudits(User admin) {
        return audits.findAll().stream()
                .filter(row -> "SUBSCRIPTION_SETTINGS_UPDATE".equals(row.getAction())
                        && row.getActor() != null && admin.getId().equals(row.getActor().getId()))
                .toList();
    }

    private java.util.List<com.company.project.module.subscription.entity.SubscriptionPlanRevision>
            planRevisions(long planId) {
        return planHistory.findByPlanId(planId, PageRequest.of(0, 50, Sort.by("id").descending())).getContent();
    }

    private Map<String, String> savedProperties(long planId) {
        Map<String, String> values = new LinkedHashMap<>();
        for (SubscriptionProperty row : properties.findBySubscriptionId(planId)) {
            values.put(row.getPropertyKey(), row.getPropertyValue());
        }
        return values;
    }

    private String validCreate(String code) {
        return "{\"code\":\"" + code + "\",\"name\":\"Initial plan\",\"price\":12000,\"currency\":\"VND\","
                + "\"durationDays\":30,\"maxTrees\":5,\"maxMembers\":8,\"maxRetroRestorations\":1,"
                + "\"saleEnabled\":false,\"reasonCode\":\"PLAN_LAUNCH\",\"note\":\"Initial launch\"}";
    }

    private String planPatch(long version, String name, int maxTrees, int maxMembers, boolean sale) {
        return "{\"version\":" + version + ",\"name\":\"" + name + "\",\"price\":12000,\"currency\":\"VND\","
                + "\"durationDays\":30,\"maxTrees\":" + maxTrees + ",\"maxMembers\":" + maxMembers
                + ",\"maxRetroRestorations\":1,\"saleEnabled\":" + sale + ",\"reasonCode\":\"PLAN_LAUNCH\"}";
    }

    private String settingsPatch(long version, int freeMaxTrees, int freeMaxMembers, boolean acknowledge) {
        return "{\"version\":" + version + ",\"freeMaxTrees\":" + freeMaxTrees
                + ",\"freeMaxMembers\":" + freeMaxMembers + ",\"newOrdersEnabled\":true,\"renewalsEnabled\":true,"
                + "\"checkoutTtlMinutes\":15,\"retroRequestsEnabled\":false"
                + ",\"acknowledgeReduction\":" + acknowledge + ",\"reasonCode\":\"QUOTA_TUNE\"}";
    }

    private String restorePatch(long version, JsonNode terms) {
        return "{\"version\":" + version + ",\"freeMaxTrees\":" + terms.at("/freeMaxTrees").asInt()
                + ",\"freeMaxMembers\":" + terms.at("/freeMaxMembers").asInt()
                + ",\"newOrdersEnabled\":" + terms.at("/newOrdersEnabled").asBoolean()
                + ",\"renewalsEnabled\":" + terms.at("/renewalsEnabled").asBoolean()
                + ",\"checkoutTtlMinutes\":" + terms.at("/checkoutTtlMinutes").asInt()
                + ",\"retroRequestsEnabled\":" + terms.at("/retroRequestsEnabled").asBoolean()
                + ",\"acknowledgeReduction\":true,\"reasonCode\":\"QUOTA_TUNE\"}";
    }

    private String bodyWith(String base, String field, String value) {
        return base.substring(0, base.length() - 1) + ",\"" + field + "\":" + value + "}";
    }

    private static String suffix() {
        return UUID.randomUUID().toString().substring(0, 8).replace("-", "").toUpperCase();
    }

    private JsonNode raw(User caller, String method, String url, String body, int status) throws Exception {
        var builder = request(HttpMethod.valueOf(method), url);
        if (caller != null) {
            builder.header("Authorization", bearer(caller));
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var out = mvc.perform(builder).andReturn();
        assertThat(out.getResponse().getStatus()).as("HTTP %s %s", method, url).isEqualTo(status);
        JsonNode parsed = json.readTree(out.getResponse().getContentAsString());
        assertThat(parsed.path("status").intValue()).isEqualTo(status);
        return parsed;
    }

    private int bare(User caller, String method, String url, String body) throws Exception {
        var builder = request(HttpMethod.valueOf(method), url);
        if (caller != null) {
            builder.header("Authorization", bearer(caller));
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(builder).andReturn().getResponse().getStatus();
    }

    private String errCode(User caller, String method, String url, String body, int status) throws Exception {
        var builder = request(HttpMethod.valueOf(method), url);
        if (caller != null) {
            builder.header("Authorization", bearer(caller));
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        var out = mvc.perform(builder).andReturn();
        JsonNode parsed = json.readTree(out.getResponse().getContentAsString());
        assertThat(out.getResponse().getStatus()).as("HTTP %s %s", method, url).isEqualTo(status);
        return parsed.path("errorCode").asText();
    }

    private User platformAdmin() {
        User admin = newUser();
        admin.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
        admin.setEmailVerified(true);
        return users.saveAndFlush(admin);
    }
}
