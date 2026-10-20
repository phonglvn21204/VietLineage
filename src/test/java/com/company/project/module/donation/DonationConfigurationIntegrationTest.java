package com.company.project.module.donation;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.donation.entity.DonationCampaign;
import com.company.project.module.donation.repository.DonationCampaignRepository;
import com.company.project.module.donation.repository.FundAccountIdentityRepository;
import com.company.project.module.donation.repository.FundAccountRepository;
import com.company.project.module.donation.repository.FundAccountVersionRepository;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

class DonationConfigurationIntegrationTest extends EventIntegrationFixture {
    @Autowired protected FundAccountRepository fundAccounts;
    @Autowired protected FundAccountVersionRepository fundVersions;
    @Autowired protected FundAccountIdentityRepository identities;
    @Autowired protected DonationCampaignRepository campaigns;
    private static final String BANK_MARKER = "SYNTHETIC-BANK";
    private static final String HOLDER_MARKER = "SYNTHETIC-HOLDER";

    protected String funds() {
        return "/api/v1/clans/" + clan.getId() + "/fund-accounts";
    }

    protected String campaignBase() {
        return "/api/v1/clans/" + clan.getId() + "/donation-campaigns";
    }

    protected JsonNode dn(User caller, String method, String url, Object body, int expected) throws Exception {
        String raw = body == null ? null : json.writeValueAsString(body);
        return raw(caller, method, url, raw, expected);
    }

    protected JsonNode raw(User caller, String method, String url, String body, int expected) throws Exception {
        MockHttpServletRequestBuilder req = request(HttpMethod.valueOf(method), url);
        if (caller != null) {
            req.header("Authorization", bearer(caller));
        }
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        MvcResult response = mvc.perform(req).andReturn();
        assertThat(response.getResponse().getStatus()).as("HTTP %s", method).isEqualTo(expected);
        JsonNode parsed = json.readTree(response.getResponse().getContentAsString());
        assertThat(parsed.path("status").intValue()).isEqualTo(expected);
        if (expected != 401) {
            assertThat(response.getResponse().getHeader("Cache-Control")).isEqualTo("no-store");
        }
        if (expected >= 400) {
            assertThat(parsed.has("data")).isFalse();
            assertThat(parsed.toString()).doesNotContain(BANK_MARKER, HOLDER_MARKER, PRIVATE_MARKER,
                    "passwordHash", "accountNumber", "select ", "insert ", "constraint", "email", "phone");
        }
        return parsed;
    }

    protected JsonNode account(boolean enabled) throws Exception {
        return dn(owner, "POST", funds(), Map.of("bankSource", BANK_MARKER,
                "accountNumber", "000" + UUID.randomUUID(), "holderName", HOLDER_MARKER, "enabled", enabled), 201).path("data");
    }

    protected ObjectNode complete(JsonNode account) {
        return json.createObjectNode().put("name", "Synthetic campaign").put("purpose", "Synthetic purpose")
                .put("cancellationRules", "Synthetic rules").put("supportContact", "Synthetic contact")
                .put("currency", "VND").put("fundAccountId", account.path("id").longValue())
                .put("expectedFundAccountVersion", account.path("version").longValue())
                .put("opensAt", "2026-01-01T00:00:00").put("closesAt", "2099-01-01T00:00:00");
    }

    protected JsonNode create(Object body) throws Exception {
        return dn(owner, "POST", campaignBase(), body, 201).path("data");
    }

    protected JsonNode open(JsonNode campaign) throws Exception {
        return dn(owner, "POST", cp(campaign) + "/open", Map.of("expectedVersion", campaign.path("version").longValue()), 200).path("data");
    }

    protected String cp(JsonNode c) {
        return campaignBase() + "/" + c.path("id").longValue();
    }

    @Test
    void accountCreatePreservesExactIdentityAndOwnerAuditWithoutMembership() throws Exception {
        JsonNode a = account(false);
        assertThat(a.path("version").longValue()).isZero();
        assertThat(a.path("enabled").booleanValue()).isFalse();
        assertThat(a.path("accountNumber").textValue()).startsWith("000");
        assertThat(a.path("verificationBasis").textValue()).isEqualTo("OWNER_DECLARED_NOT_BANK_VERIFIED");
        assertThat(memberships.existsByUserIdAndClanId(owner.getId(), clan.getId())).isFalse();
        JsonNode list = dn(owner, "GET", funds(), null, 200);
        assertThat(list.at("/data/totalElements").longValue()).isEqualTo(1);
        assertThat(list.at("/data/content/0/id").longValue()).isEqualTo(a.path("id").longValue());
        tx(() -> {
            var snapshot = fundVersions.findById(a.path("snapshotId").longValue()).orElseThrow();
            assertThat(snapshot.getRecordedBy().getId()).isEqualTo(owner.getId());
            assertThat(snapshot.getConfigVersion()).isZero();
            assertThat(snapshot.getCreatedAt()).isNotNull();
        });
    }

    @Test
    void patchAppendsSnapshotEvenForNoopAndRejectsStaleVersion() throws Exception {
        JsonNode a = account(true);
        String path = funds() + "/" + a.path("id").longValue();
        JsonNode first = dn(owner, "PATCH", path, Map.of("expectedVersion", 0, "holderName", "Synthetic replacement"), 200).path("data");
        JsonNode second = dn(owner, "PATCH", path, Map.of("expectedVersion", 1, "enabled", true), 200).path("data");
        assertThat(first.path("version").longValue()).isEqualTo(1);
        assertThat(second.path("version").longValue()).isEqualTo(2);
        assertThat(second.path("holderName").textValue()).isEqualTo("Synthetic replacement");
        assertThat(first.path("snapshotId").longValue()).isNotEqualTo(a.path("snapshotId").longValue());
        dn(owner, "PATCH", path, Map.of("expectedVersion", 0, "enabled", false), 409);
        assertThat(fundVersions.findById(a.path("snapshotId").longValue()).orElseThrow().getHolderName()).isEqualTo(HOLDER_MARKER);
        assertThat(fundAccounts.findById(a.path("id").longValue()).orElseThrow().getVersion()).isEqualTo(2);
    }

    @Test
    void sameIdentityCanBeReusedWithoutPublicLookupOrRetargeting() throws Exception {
        JsonNode a = account(true);
        Clan other = newClan(owner);
        JsonNode b = dn(owner, "POST", "/api/v1/clans/" + other.getId() + "/fund-accounts",
                Map.of("bankSource", BANK_MARKER, "accountNumber", a.path("accountNumber").textValue(),
                        "holderName", "Synthetic other receiver"), 201).path("data");
        tx(() -> assertThat(fundAccounts.findById(a.path("id").longValue()).orElseThrow().getIdentity().getId())
                .isEqualTo(fundAccounts.findById(b.path("id").longValue()).orElseThrow().getIdentity().getId()));
        dn(reader, "GET", funds(), null, 403);
        dn(owner, "PATCH", funds() + "/" + a.path("id").longValue(),
                Map.of("expectedVersion", 0, "accountNumber", "999"), 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST fund", "PATCH fund", "GET fund", "POST campaign", "PATCH campaign", "open", "close", "cancel"})
    void memberCannotManageEvenUnknownSensitiveResource(String operation) throws Exception {
        JsonNode a = account(true);
        switch (operation) {
            case "POST fund" -> dn(reader, "POST", funds(), Map.of("bankSource", "FAKE", "accountNumber", "000", "holderName", "Fake"), 403);
            case "PATCH fund" -> dn(reader, "PATCH", funds() + "/9223372036854775807", Map.of("expectedVersion", 0, "enabled", false), 403);
            case "GET fund" -> dn(reader, "GET", funds(), null, 403);
            case "POST campaign" -> dn(reader, "POST", campaignBase(), complete(a), 403);
            case "PATCH campaign" -> dn(reader, "PATCH", campaignBase() + "/9223372036854775807", Map.of("expectedVersion", 0, "name", "Fake"), 403);
            case "cancel" -> dn(reader, "POST", campaignBase() + "/9223372036854775807/cancel", Map.of("expectedVersion", 0, "reason", "Fake"), 403);
            default -> dn(reader, "POST", campaignBase() + "/9223372036854775807/" + operation, Map.of("expectedVersion", 0), 403);
        }
    }

    @Test
    void jwtFailuresDoNotReadFinance() throws Exception {
        raw(null, "GET", funds(), null, 401);
        MvcResult invalid = mvc.perform(request(HttpMethod.GET, campaignBase()).header("Authorization", "Bearer invalid")).andReturn();
        assertThat(invalid.getResponse().getStatus()).isEqualTo(401);
        assertThat(json.readTree(invalid.getResponse().getContentAsString()).has("data")).isFalse();
        String token = bearer(owner);
        owner.setStatus(UserStatus.INACTIVE);
        users.saveAndFlush(owner);
        MvcResult inactive = mvc.perform(request(HttpMethod.GET, funds()).header("Authorization", token)).andReturn();
        assertThat(inactive.getResponse().getStatus()).isEqualTo(401);
        assertThat(json.readTree(inactive.getResponse().getContentAsString()).has("data")).isFalse();
    }

    @ParameterizedTest
    @EnumSource(MembershipStatus.class)
    void campaignReadsRequireActiveMembershipNotRoleText(MembershipStatus status) throws Exception {
        JsonNode c = open(create(complete(account(true))));
        var membership = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
        membership.setStatus(status);
        memberships.saveAndFlush(membership);
        int expected = status == MembershipStatus.ACTIVE ? 200 : 404;
        JsonNode response = dn(reader, "GET", cp(c), null, expected);
        dn(reader, "GET", campaignBase(), null, expected);
        assertThat(response.toString()).doesNotContain(BANK_MARKER, HOLDER_MARKER, "accountNumber", "bankSource", "donor", "passwordHash");
    }

    @Test
    void missingOrNullOwnerClanFailClosed() throws Exception {
        Clan legacy = newClan(null);
        for (Long id : new Long[]{legacy.getId(), Long.MAX_VALUE}) {
            dn(owner, "POST", "/api/v1/clans/" + id + "/donation-campaigns", Map.of("name", "Fake"), 403);
            dn(owner, "GET", "/api/v1/clans/" + id + "/donation-campaigns", null, 404);
        }
    }

    @Test
    void draftIsPrivateAndCanHaveNoDatesOrAccount() throws Exception {
        JsonNode c = create(Map.of("name", "Synthetic draft"));
        assertThat(c.path("status").textValue()).isEqualTo("DRAFT");
        dn(reader, "GET", cp(c), null, 404);
        assertThat(dn(reader, "GET", campaignBase(), null, 200).at("/data/totalElements").longValue()).isZero();
        assertThat(dn(owner, "GET", campaignBase(), null, 200).at("/data/totalElements").longValue()).isEqualTo(1);
        dn(owner, "POST", cp(c) + "/open", Map.of("expectedVersion", 0), 400);
        assertThat(campaigns.findById(c.path("id").longValue()).orElseThrow().getVersion()).isZero();
    }

    @Test
    void lifecycleUsesExpectedVersionAndRecordsActorAndBusinessZone() throws Exception {
        Instant before = Instant.now();
        JsonNode c = open(create(complete(account(true))));
        assertThat(c.path("version").longValue()).isEqualTo(1);
        LocalDateTime opened = LocalDateTime.parse(c.path("openedAt").textValue());
        assertThat(opened).isBetween(LocalDateTime.ofInstant(before.minusSeconds(1), ZoneId.of("Asia/Ho_Chi_Minh")),
                LocalDateTime.ofInstant(Instant.now().plusSeconds(1), ZoneId.of("Asia/Ho_Chi_Minh")));
        dn(owner, "POST", cp(c) + "/close", Map.of("expectedVersion", 0), 409);
        JsonNode closed = dn(owner, "POST", cp(c) + "/close", Map.of("expectedVersion", 1), 200).path("data");
        dn(owner, "POST", cp(c) + "/open", Map.of("expectedVersion", 2), 409);
        JsonNode cancelled = dn(owner, "POST", cp(c) + "/cancel", Map.of("expectedVersion", 2, "reason", "Synthetic cancel"), 200).path("data");
        assertThat(closed.path("closedAt").isTextual()).isTrue();
        assertThat(cancelled.path("version").longValue()).isEqualTo(3);
        dn(owner, "POST", cp(c) + "/cancel", Map.of("expectedVersion", 3, "reason", "Again"), 409);
        tx(() -> {
            DonationCampaign stored = campaigns.findById(c.path("id").longValue()).orElseThrow();
            assertThat(stored.getOpenedBy().getId()).isEqualTo(owner.getId());
            assertThat(stored.getClosedBy().getId()).isEqualTo(owner.getId());
            assertThat(stored.getCancelledBy().getId()).isEqualTo(owner.getId());
        });
    }

    @Test
    void draftCancelRequiresReasonAndDoesNotCreateFinancialRecords() throws Exception {
        JsonNode c = create(Map.of("name", "Draft"));
        dn(owner, "POST", cp(c) + "/cancel", Map.of("expectedVersion", 0), 400);
        JsonNode response = dn(owner, "POST", cp(c) + "/cancel", Map.of("expectedVersion", 0, "reason", "Synthetic"), 200).path("data");
        assertThat(response.path("status").textValue()).isEqualTo("CANCELLED");
        assertThat(response.path("openedAt").isNull()).isTrue();
        tx(() -> assertThat(em.createQuery("select count(d) from Donation d where d.clan.id = :id", Long.class)
                .setParameter("id", clan.getId()).getSingleResult()).isZero());
    }

    @ParameterizedTest
    @ValueSource(strings = {"purpose", "cancellationRules", "supportContact", "opensAt", "fundAccountId"})
    void openingRequiresCompleteTermsAndReceivingSnapshot(String missing) throws Exception {
        ObjectNode body = complete(account(true));
        body.remove(missing);
        if (missing.equals("fundAccountId")) {
            body.remove("expectedFundAccountVersion");
        }
        if (missing.equals("opensAt")) {
            body.remove("closesAt");
        }
        JsonNode c = create(body);
        dn(owner, "POST", cp(c) + "/open", Map.of("expectedVersion", 0), 400);
        assertThat(campaigns.findById(c.path("id").longValue()).orElseThrow().getVersion()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "purpose", "cancellationRules", "eventId", "fundAccountId", "currency", "targetAmount", "opensAt", "closesAt"})
    void openedTermsCannotBePatchedEvenToSameValue(String field) throws Exception {
        ObjectNode original = complete(account(true)).put("targetAmount", 1000000);
        original.putNull("eventId");
        JsonNode c = open(create(original));
        ObjectNode patch = json.createObjectNode().put("expectedVersion", 1);
        patch.set(field, original.get(field));
        if (field.equals("fundAccountId")) {
            patch.set("expectedFundAccountVersion", original.get("expectedFundAccountVersion"));
        }
        dn(owner, "PATCH", cp(c), patch, 409);
        assertThat(campaigns.findById(c.path("id").longValue()).orElseThrow().getVersion()).isEqualTo(1);
    }

    @Test
    void supportContactCanChangeWithoutChangingFrozenTerms() throws Exception {
        JsonNode c = open(create(complete(account(true))));
        JsonNode changed = dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 1, "supportContact", "Synthetic new contact"), 200).path("data");
        assertThat(changed.path("version").longValue()).isEqualTo(2);
        assertThat(changed.path("purpose")).isEqualTo(c.path("purpose"));
        dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 2, "supportContact", "Synthetic new contact"), 200);
        dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 2, "supportContact", "Stale"), 409);
    }

    @Test
    void accountChangesNeverRetargetCampaignSnapshotAndOpenRejectsOldSnapshot() throws Exception {
        JsonNode a = account(false);
        JsonNode c = create(complete(a));
        dn(owner, "POST", cp(c) + "/open", Map.of("expectedVersion", 0), 409);
        JsonNode updated = dn(owner, "PATCH", funds() + "/" + a.path("id").longValue(),
                Map.of("expectedVersion", 0, "enabled", true, "holderName", "Synthetic changed holder"), 200).path("data");
        dn(owner, "POST", cp(c) + "/open", Map.of("expectedVersion", 0), 409);
        JsonNode read = dn(owner, "GET", cp(c), null, 200).path("data");
        assertThat(read.path("fundAccountVersionId").longValue()).isEqualTo(a.path("snapshotId").longValue());
        dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 0, "fundAccountId", a.path("id").longValue(), "expectedFundAccountVersion", 0), 409);
        JsonNode fresh = dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 0, "fundAccountId", a.path("id").longValue(),
                "expectedFundAccountVersion", updated.path("version").longValue()), 200).path("data");
        JsonNode opened = open(fresh);
        assertThat(opened.path("fundAccountVersionId").longValue()).isEqualTo(updated.path("snapshotId").longValue());
    }

    @ParameterizedTest
    @EnumSource(EventStatus.class)
    void openingRequiresPublishedEvent(EventStatus status) throws Exception {
        Event event = event(status);
        JsonNode c = create(complete(account(true)).put("eventId", event.getId()));
        int expected = status == EventStatus.PUBLISHED ? 200 : 409;
        dn(owner, "POST", cp(c) + "/open", Map.of("expectedVersion", 0), expected);
    }

    @Test
    void differentClanReferencesCannotBeAttached() throws Exception {
        Clan other = newClan(owner);
        Event event = events.saveAndFlush(Event.builder().clan(other).name("Synthetic other event")
                .startTime(START).status(EventStatus.PUBLISHED).build());
        dn(owner, "POST", campaignBase(), complete(account(true)).put("eventId", event.getId()), 400);
        JsonNode a = dn(owner, "POST", "/api/v1/clans/" + other.getId() + "/fund-accounts",
                Map.of("bankSource", "FAKE", "accountNumber", UUID.randomUUID().toString(), "holderName", "Fake"), 201).path("data");
        dn(owner, "POST", campaignBase(), complete(a), 400);
        JsonNode c = create(Map.of("name", "Draft"));
        dn(owner, "GET", "/api/v1/clans/" + other.getId() + "/donation-campaigns/" + c.path("id").longValue(), null, 404);
    }

    @Test
    void memberVisibilityAndCountFollowLocationAndGenealogyReferences() throws Exception {
        Event e = event(EventStatus.PUBLISHED, START, null, member, location);
        JsonNode c = open(create(complete(account(true)).put("eventId", e.getId())));
        dn(reader, "GET", cp(c), null, 200);
        tx(() -> locations.findById(location.getId()).orElseThrow().setVisibility(LocationVisibility.PRIVATE));
        dn(reader, "GET", cp(c), null, 404);
        assertThat(dn(reader, "GET", campaignBase(), null, 200).at("/data/totalElements").longValue()).isZero();
        dn(owner, "GET", cp(c), null, 200);
        tx(() -> {
            locations.findById(location.getId()).orElseThrow().setVisibility(LocationVisibility.MEMBERS_ONLY);
            members.findById(member.getId()).orElseThrow().setVisibility(GenealogyVisibility.RESTRICTED);
        });
        dn(reader, "GET", cp(c), null, 404);
        tx(() -> members.findById(member.getId()).orElseThrow().setErasurePending(true));
        dn(owner, "GET", cp(c), null, 404);
        dn(reader, "GET", cp(c), null, 404);
        assertThat(dn(owner, "GET", campaignBase(), null, 200).at("/data/totalElements").longValue()).isZero();
        dn(owner, "PATCH", cp(c), json.createObjectNode().put("expectedVersion", 1).putNull("eventId"), 409);
        assertThat(campaigns.findById(c.path("id").longValue()).orElseThrow().getVersion()).isEqualTo(1);
    }

    @Test
    void privateReferenceIsNotEligibleForOpenEvenForOwner() throws Exception {
        location.setVisibility(LocationVisibility.PRIVATE);
        locations.saveAndFlush(location);
        Event e = event(EventStatus.PUBLISHED, START, null, null, location);
        JsonNode c = create(complete(account(true)).put("eventId", e.getId()));
        dn(owner, "POST", cp(c) + "/open", Map.of("expectedVersion", 0), 400);
    }

    @Test
    void pagingIsStableAndCountsDoNotIncludeDrafts() throws Exception {
        JsonNode a = account(true);
        JsonNode first = open(create(complete(a)));
        JsonNode second = open(create(complete(a)));
        JsonNode third = open(create(complete(a)));
        create(Map.of("name", "Hidden draft"));
        JsonNode p0 = dn(reader, "GET", campaignBase() + "?page=0&size=2", null, 200);
        JsonNode p1 = dn(reader, "GET", campaignBase() + "?page=1&size=2", null, 200);
        assertThat(ids(p0)).containsExactly(third.path("id").longValue(), second.path("id").longValue());
        assertThat(ids(p1)).containsExactly(first.path("id").longValue());
        assertThat(p0.at("/data/totalElements").longValue()).isEqualTo(3);
        assertThat(p1.at("/data/totalElements").longValue()).isEqualTo(3);
        assertThat(dn(reader, "GET", campaignBase() + "?status=DRAFT", null, 200).at("/data/totalElements").longValue()).isZero();
    }

    @Test
    void patchCandidateValidationIsAtomicAndNullClearsDraftFields() throws Exception {
        JsonNode c = create(complete(account(true)));
        dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 0, "name", "Changed", "closesAt", "2025-01-01T00:00:00"), 400);
        JsonNode read = dn(owner, "GET", cp(c), null, 200).path("data");
        assertThat(read.path("version").longValue()).isZero();
        assertThat(read.path("name")).isEqualTo(c.path("name"));
        JsonNode cleared = dn(owner, "PATCH", cp(c), json.createObjectNode().put("expectedVersion", 0)
                .putNull("purpose").putNull("fundAccountId").putNull("opensAt").putNull("closesAt"), 200).path("data");
        assertThat(cleared.path("purpose").isNull()).isTrue();
        assertThat(cleared.path("fundAccountVersionId").isNull()).isTrue();
        assertThat(cleared.path("version").longValue()).isEqualTo(1);
    }

    @Test
    void targetIsSoftAggregateWithoutPerDonationCapAndNoAutomaticLifecycle() throws Exception {
        JsonNode c = create(complete(account(true)).put("targetAmount", new BigDecimal("100000000000000000000")));
        assertThat(c.path("targetAmount").decimalValue()).isEqualByComparingTo("100000000000000000000");
        assertThat(c.path("status").textValue()).isEqualTo("DRAFT");
        JsonNode opened = open(c);
        assertThat(opened.path("status").textValue()).isEqualTo("OPEN");
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "size=0", "size=101", "page=1&page=2", "sort=id", "status=bad", "status=", "size=1.0", "page=2147483647&size=100"})
    void listQueriesRejectUnknownDuplicateAndInvalidParameters(String query) throws Exception {
        dn(owner, "GET", campaignBase() + "?" + query, null, 400);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "[]", "null", "{\"name\":\"A\",\"name\":\"B\"}", "{\"name\":\"A\"} {}",
            "{\"name\":null}", "{\"name\":\" \"}", "{\"name\":\"A\",\"ownerId\":1}",
            "{\"name\":\"A\",\"targetAmount\":1.0}", "{\"name\":\"A\",\"targetAmount\":1e3}",
            "{\"name\":\"A\",\"targetAmount\":\"100\"}", "{\"name\":\"A\",\"targetAmount\":0}",
            "{\"name\":\"A\",\"currency\":\"USD\"}", "{\"name\":\"A\",\"eventId\":\"1\"}",
            "{\"name\":\"A\",\"eventId\":0}", "{\"name\":\"A\",\"expectedFundAccountVersion\":0}",
            "{\"name\":\"A\",\"opensAt\":\"2026-02-30T00:00:00\"}",
            "{\"name\":\"A\",\"opensAt\":\"2026-01-01T00:00:00Z\"}"})
    void rawCampaignBodiesAreStrictAndNeverCreatePartialData(String body) throws Exception {
        long before = campaigns.count();
        raw(owner, "POST", campaignBase(), body, 400);
        assertThat(campaigns.count()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"{}", "{\"bankSource\":\"FAKE\",\"accountNumber\":1,\"holderName\":\"X\"}",
            "{\"bankSource\":\"FAKE\",\"accountNumber\":\" 000\",\"holderName\":\"X\"}",
            "{\"bankSource\":\"FAKE\",\"accountNumber\":\"000\",\"holderName\":\"X\",\"enabled\":\"true\"}",
            "{\"bankSource\":\"FAKE\",\"accountNumber\":\"000\",\"holderName\":\"X\",\"receiverId\":1}",
            "{\"bankSource\":\"FAKE\",\"accountNumber\":\"000\",\"holderName\":\"X\",\"holderName\":\"Y\"}"})
    void rawAccountBodiesDoNotCoerceOrAcceptActorFields(String body) throws Exception {
        long before = fundAccounts.count();
        raw(owner, "POST", funds(), body, 400);
        assertThat(fundAccounts.count()).isEqualTo(before);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "1.0", "1e0", "\"0\"", "null", "true", "9223372036854775808"})
    void patchVersionMustBeAnExactNonnegativeLongForBothResources(String value) throws Exception {
        JsonNode a = account(true);
        JsonNode c = create(Map.of("name", "Draft"));
        raw(owner, "PATCH", funds() + "/" + a.path("id").longValue(),
                "{\"expectedVersion\":" + value + ",\"enabled\":false}", 400);
        raw(owner, "PATCH", cp(c), "{\"expectedVersion\":" + value + ",\"name\":\"Changed\"}", 400);
        assertThat(fundAccounts.findById(a.path("id").longValue()).orElseThrow().getVersion()).isZero();
        assertThat(campaigns.findById(c.path("id").longValue()).orElseThrow().getVersion()).isZero();
    }

    @Test
    void expiredWindowCannotOpenButFutureWindowCanBePublishedWithoutStartingItEarly() throws Exception {
        ObjectNode body = complete(account(true)).put("opensAt", "2020-01-01T00:00:00").put("closesAt", "2021-01-01T00:00:00");
        JsonNode expired = create(body);
        dn(owner, "POST", cp(expired) + "/open", Map.of("expectedVersion", 0), 409);
        JsonNode future = create(complete(account(true)).put("opensAt", "2098-01-01T00:00:00"));
        assertThat(open(future).path("opensAt").textValue()).isEqualTo("2098-01-01T00:00:00");
    }

    @Test
    void cancelledCampaignCannotBePatchedAndClosedSupportCanBeMaintained() throws Exception {
        JsonNode c = open(create(complete(account(true))));
        JsonNode closed = dn(owner, "POST", cp(c) + "/close", Map.of("expectedVersion", 1), 200).path("data");
        dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 2, "supportContact", "Synthetic closed support"), 200);
        dn(owner, "POST", cp(closed) + "/cancel", Map.of("expectedVersion", 3, "reason", "Synthetic"), 200);
        dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 4, "supportContact", "Synthetic forbidden"), 409);
    }

    @Test
    void contentTypeAndMutationQueryAreStrict() throws Exception {
        JsonNode c = create(Map.of("name", "Draft"));
        dn(owner, "POST", cp(c) + "/open?role=LEADER", Map.of("expectedVersion", 0), 400);
        MvcResult response = mvc.perform(request(HttpMethod.POST, campaignBase()).header("Authorization", bearer(owner))
                .contentType(MediaType.TEXT_PLAIN).content("private-marker")).andReturn();
        assertThat(response.getResponse().getStatus()).isEqualTo(415);
        assertThat(response.getResponse().getContentAsString()).doesNotContain("private-marker");
    }

    @Test
    void simultaneousDraftReferenceAndContentChangesConsumeExactlyOneVersion() throws Exception {
        Event firstEvent = event(EventStatus.DRAFT);
        Event secondEvent = event(EventStatus.DRAFT);
        JsonNode firstAccount = account(true);
        JsonNode secondAccount = account(true);
        JsonNode c = create(complete(firstAccount).put("eventId", firstEvent.getId()));
        JsonNode updated = dn(owner, "PATCH", cp(c), Map.of("expectedVersion", 0,
                "eventId", secondEvent.getId(), "fundAccountId", secondAccount.path("id").longValue(),
                "expectedFundAccountVersion", 0, "name", "Synthetic combined update"), 200).path("data");
        assertThat(updated.path("version").longValue()).isEqualTo(1);
        assertThat(updated.path("eventId").longValue()).isEqualTo(secondEvent.getId());
        assertThat(updated.path("fundAccountVersionId").longValue()).isEqualTo(secondAccount.path("snapshotId").longValue());
        assertThat(campaigns.findById(c.path("id").longValue()).orElseThrow().getVersion()).isEqualTo(1);
    }
}
