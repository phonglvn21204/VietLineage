package com.company.project.module.event.controller;

import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;

import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class EventAnniversaryIntegrationTest extends EventIntegrationFixture {
    @Autowired
    private ClanRoleRepository roles;
    private String anniversary;

    @BeforeEach
    void source() {
        anniversary = "/api/v1/clans/" + clan.getId() + "/members/" + member.getId() + "/anniversaries";
        tx(() -> members.findById(member.getId()).orElseThrow().setDeathAnniversary(GenealogyDate.builder()
                .calendar(GenealogyCalendar.LUNAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                .month(1).day(1).leapMonth(false).build()));
    }

    private Map<String, Object> body() throws Exception {
        JsonNode p = send(owner, "GET", anniversary + "?year=2024", null, 200).path("data");
        return Map.of("year", 2024, "time", "09:00:00", "name", "Synthetic anniversary",
                "expectedTreeVersion", p.path("treeVersion").longValue(),
                "expectedMemberVersion", p.path("memberVersion").longValue());
    }

    @Test
    void generatedMemorialKeepsChosenCoordinatorAndDoesNotSilentlyReassignOnRetry() throws Exception {
        Map<String, Object> assigned = new HashMap<>(body());
        assigned.put("responsibleUserId", reader.getId());
        JsonNode first = send(owner, "POST", anniversary, assigned, 200).at("/data/0");
        assertThat(first.path("responsibleUserId").longValue()).isEqualTo(reader.getId());
        assertThat(first.path("organizerId").longValue()).isEqualTo(owner.getId());
        assertThat(send(owner, "POST", anniversary, assigned, 200).at("/data/0/id")).isEqualTo(first.path("id"));
        assigned.put("responsibleUserId", owner.getId());
        send(owner, "POST", anniversary, assigned, 409);
    }

    @Test
    void previewAndIdempotentDraftCreationDoNotPublishOrModifySource() throws Exception {
        JsonNode p = send(owner, "GET", anniversary + "?year=2024", null, 200).path("data");
        assertThat(p.path("status").asText()).isEqualTo("READY");
        assertThat(p.at("/occurrences/0/solarDate").asText()).isEqualTo("2024-02-10");
        Map<String, Object> body = body();
        JsonNode first = send(owner, "POST", anniversary, body, 200).at("/data/0");
        JsonNode second = send(owner, "POST", anniversary, body, 200).at("/data/0");
        assertThat(second.path("id")).isEqualTo(first.path("id"));
        assertThat(second.path("version")).isEqualTo(first.path("version"));
        assertThat(second.path("startTime")).isEqualTo(first.path("startTime"));
        assertThat(first.path("status").asText()).isEqualTo("DRAFT");
        assertThat(first.path("type").asText()).isEqualTo("MEMORIAL");
        assertThat(events.findByRelatedMemberIdAndOccurrenceYear(member.getId(), 2024)).hasSize(1);
        assertThat(members.findById(member.getId()).orElseThrow().getVersion()).isEqualTo(p.path("memberVersion").longValue());
        assertThat(first.toString()).doesNotContain("occurrenceKey", "rawText", "email", "phone");
        assertThat(ids(send(reader, "GET", base, null, 200))).isEmpty();
    }

    @Test
    void staleSourceVersionRollsBackWithoutCreatingEvent() throws Exception {
        var body = body();
        tx(() -> members.findById(member.getId()).orElseThrow().setBiography("Synthetic changed source"));
        error(owner, "POST", anniversary, body, 409, "EVENT_VERSION_CONFLICT");
        assertThat(events.findByRelatedMemberIdAndOccurrenceYear(member.getId(), 2024)).isEmpty();
    }

    @Test
    void privacyHoldBlocksPreviewAndMaterialization() throws Exception {
        var body = body();
        JsonNode request = privacyRequest();
        send(owner, "POST", privacyBase() + "/" + request.path("id").longValue() + "/process",
                privacyBody(request, false), 200);
        error(owner, "GET", anniversary + "?year=2024", null, 409, "EVENT_PRIVACY_HOLD");
        error(owner, "POST", anniversary, body, 409, "EVENT_PRIVACY_HOLD");
    }

    @Test
    void readerAndOutsiderCannotGenerateOrInspectPrivateSource() throws Exception {
        var body = body();
        send(reader, "GET", anniversary + "?year=2024", null, 403);
        send(reader, "POST", anniversary, body, 403);
        send(newUser(), "GET", anniversary + "?year=2024", null, 403);
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?year=1899", "?year=2099", "?year=2024&year=2025", "?year=2024&rawText=x"})
    void queryIsStrict(String suffix) throws Exception {
        send(owner, "GET", anniversary + suffix, null, 400);
    }

    @Test
    void directoryShowsOnlyVisibleDeceasedProfilesAndDoesNotLeakDraftEventIds() throws Exception {
        tx(() -> {
            var profile = members.findById(member.getId()).orElseThrow();
            profile.setLifeStatus(LifeStatus.DECEASED);
            profile.setVisibility(GenealogyVisibility.MEMBERS_ONLY);
        });
        String directory = "/api/v1/clans/" + clan.getId() + "/anniversaries";
        String query = "?year=2024&month=2&search=synthetic&page=0&size=1";
        JsonNode initial = send(reader, "GET", directory + query, null, 200).path("data");
        assertThat(initial.path("totalElements").longValue()).isEqualTo(1);
        assertThat(initial.at("/content/0/memberId").longValue()).isEqualTo(member.getId());
        assertThat(initial.at("/content/0/solarDate").asText()).isEqualTo("2024-02-10");
        long eventId = send(owner, "POST", anniversary, body(), 200).at("/data/0/id").longValue();
        JsonNode managed = send(owner, "GET", directory + query, null, 200).at("/data/content/0");
        assertThat(managed.path("eventId").longValue()).isEqualTo(eventId);
        assertThat(managed.path("creationStatus").asText()).isEqualTo("CREATED");
        JsonNode read = send(reader, "GET", directory + query, null, 200).at("/data/content/0");
        assertThat(read.path("eventId").isNull() || read.path("eventId").isMissingNode()).isTrue();
        assertThat(read.path("creationStatus").asText()).isEqualTo("NOT_VISIBLE_OR_NOT_CREATED");
        tx(() -> members.findById(member.getId()).orElseThrow().setVisibility(GenealogyVisibility.RESTRICTED));
        assertThat(send(reader, "GET", directory + query, null, 200).at("/data/totalElements").longValue()).isZero();
        assertThat(send(owner, "GET", directory + query, null, 200).at("/data/totalElements").longValue()).isEqualTo(1);
        send(newUser(), "GET", directory + query, null, 404);
        tx(() -> members.findById(member.getId()).orElseThrow().setLifeStatus(LifeStatus.ALIVE));
        assertThat(send(owner, "GET", directory + query, null, 200).at("/data/totalElements").longValue()).isZero();
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "?year=2024&month=13", "?year=2024&size=101", "?year=2024&from=2024-02-30&to=2024-03-01",
            "?year=2024&from=2024-01-01", "?year=2024&year=2025"})
    void directoryValidatesQuery(String query) throws Exception {
        send(owner, "GET", "/api/v1/clans/" + clan.getId() + "/anniversaries" + query, null, 400);
    }

    @Test
    void unknownSourceDoesNotInferFromDeathDate() throws Exception {
        tx(() -> members.findById(member.getId()).orElseThrow().setDeathAnniversary(null));
        JsonNode p = send(owner, "GET", anniversary + "?year=2024", null, 200).path("data");
        assertThat(p.path("status").asText()).isEqualTo("NOT_SCHEDULED");
        assertThat(p.path("occurrences")).isEmpty();
        send(owner, "POST", anniversary, body(), 409);
    }

    @Test
    void invalidLegacyAliveProfileDoesNotBecomeAMemorialOccurrence() throws Exception {
        tx(() -> members.findById(member.getId()).orElseThrow().setLifeStatus(LifeStatus.ALIVE));
        JsonNode p = send(owner, "GET", anniversary + "?year=2024", null, 200).path("data");
        assertThat(p.path("reason").asText()).isEqualTo("ALIVE_PROFILE_NOT_ELIGIBLE");
        send(owner, "POST", anniversary, body(), 409);
        assertThat(events.findByRelatedMemberIdAndOccurrenceYear(member.getId(), 2024)).isEmpty();
    }

    @Test
    void changedGeneratedEventIsNotOverwrittenByRetry() throws Exception {
        var body = body();
        long id = send(owner, "POST", anniversary, body, 200).at("/data/0/id").longValue();
        send(owner, "PATCH", base + "/" + id, Map.of("expectedVersion", 0, "name", "Edited"), 200);
        send(owner, "POST", anniversary, body, 409);
        assertThat(events.findById(id).orElseThrow().getName()).isEqualTo("Edited");
        assertThat(events.findById(id).orElseThrow().getStatus()).isEqualTo(EventStatus.DRAFT);
    }

    @Test
    void mergeMovesGeneratedReferenceAndSourceCannotBeReattached() throws Exception {
        long id = send(owner, "POST", anniversary, body(), 200).at("/data/0/id").longValue();
        var target = newMember(tree, "Synthetic target");
        send(owner, "POST", treeBase() + "/merge", mergeBody(target), 200);
        assertThat(events.findById(id).orElseThrow().getRelatedMember().getId()).isEqualTo(target.getId());
        send(owner, "GET", anniversary + "?year=2024", null, 400);
        assertThat(events.findById(id).orElseThrow().getVersion()).isGreaterThan(0);
    }

    @Test
    void detachedOccurrenceCannotCauseDuplicateKeyOrRestoreOldReference() throws Exception {
        var body = body();
        long id = send(owner, "POST", anniversary, body, 200).at("/data/0/id").longValue();
        Map<String, Object> patch = new HashMap<>();
        patch.put("expectedVersion", 0);
        patch.put("relatedMemberId", null);
        send(owner, "PATCH", base + "/" + id, patch, 200);
        send(owner, "POST", anniversary, body, 409);
        assertThat(events.findById(id).orElseThrow().getRelatedMember()).isNull();
    }

    @Test
    void directoryEnforcesManagerAclFiltersLifecycleStatesAndSupportsLunarLeapSolarSearchPagination() throws Exception {
        User manager = newUser();
        User pendingManager = newUser();
        tx(() -> {
            ClanRole managerRole = roles.saveAndFlush(ClanRole.builder()
                    .clan(clan).code(ClanRoleType.CLAN_MANAGER).name("Manager").build());
            memberships.saveAndFlush(ClanMembership.builder()
                    .user(manager).clan(clan).role(managerRole).status(MembershipStatus.ACTIVE).build());
            memberships.saveAndFlush(ClanMembership.builder()
                    .user(pendingManager).clan(clan).role(managerRole).status(MembershipStatus.PENDING).build());
            tree.setAnniversaryLeapPolicy(AnniversaryLeapPolicy.BOTH);
            tree.setAnniversaryDay30Policy(AnniversaryDay30Policy.LAST_DAY);
            trees.saveAndFlush(tree);

            var primary = members.findById(member.getId()).orElseThrow();
            primary.setFullName("Đặng Văn Nguyên");
            primary.setLifeStatus(LifeStatus.DECEASED);
            primary.setVisibility(GenealogyVisibility.MEMBERS_ONLY);
            primary.setDeathAnniversary(GenealogyDate.builder()
                    .calendar(GenealogyCalendar.LUNAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                    .month(12).day(30).leapMonth(false).build());
            members.saveAndFlush(primary);

            FamilyMember restricted = members.saveAndFlush(FamilyMember.builder()
                    .familyTree(tree).fullName("Đặng Thị Riêng").lifeStatus(LifeStatus.DECEASED)
                    .visibility(GenealogyVisibility.RESTRICTED)
                    .deathAnniversary(GenealogyDate.builder()
                            .calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                            .month(2).day(29).build())
                    .build());
            FamilyMember leapProfile = members.saveAndFlush(FamilyMember.builder()
                    .familyTree(tree).fullName("Nguyễn Thị Nhuận").lifeStatus(LifeStatus.DECEASED)
                    .visibility(GenealogyVisibility.MEMBERS_ONLY)
                    .deathAnniversary(GenealogyDate.builder()
                            .calendar(GenealogyCalendar.LUNAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                            .month(2).day(15).leapMonth(true).build())
                    .build());
            FamilyMember unknownLife = members.saveAndFlush(FamilyMember.builder()
                    .familyTree(tree).fullName("Nguyễn Chưa Rõ").lifeStatus(LifeStatus.UNKNOWN)
                    .visibility(GenealogyVisibility.MEMBERS_ONLY)
                    .deathAnniversary(GenealogyDate.builder()
                            .calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                            .month(3).day(10).build())
                    .build());
            FamilyMember incomplete = members.saveAndFlush(FamilyMember.builder()
                    .familyTree(tree).fullName("Nguyễn Thiếu Ngày").lifeStatus(LifeStatus.DECEASED)
                    .visibility(GenealogyVisibility.MEMBERS_ONLY)
                    .deathAnniversary(GenealogyDate.builder()
                            .calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.MONTH).qualifier(DateQualifier.EXACT)
                            .month(4).build())
                    .build());
            FamilyMember archived = members.saveAndFlush(FamilyMember.builder()
                    .familyTree(tree).fullName("Nguyễn Lưu Trữ").lifeStatus(LifeStatus.DECEASED)
                    .visibility(GenealogyVisibility.MEMBERS_ONLY).archived(true)
                    .deathAnniversary(GenealogyDate.builder()
                            .calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                            .month(5).day(1).build())
                    .build());
            FamilyMember merged = members.saveAndFlush(FamilyMember.builder()
                    .familyTree(tree).fullName("Nguyễn Đã Gộp").lifeStatus(LifeStatus.DECEASED)
                    .visibility(GenealogyVisibility.MEMBERS_ONLY).mergedInto(primary)
                    .deathAnniversary(GenealogyDate.builder()
                            .calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                            .month(5).day(2).build())
                    .build());
            FamilyMember erasure = members.saveAndFlush(FamilyMember.builder()
                    .familyTree(tree).fullName("Nguyễn Đang Xóa").lifeStatus(LifeStatus.DECEASED)
                    .visibility(GenealogyVisibility.MEMBERS_ONLY).erasurePending(true)
                    .deathAnniversary(GenealogyDate.builder()
                            .calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.DAY).qualifier(DateQualifier.EXACT)
                            .month(5).day(3).build())
                    .build());
            assertThat(List.of(restricted.getId(), leapProfile.getId(), unknownLife.getId(),
                    incomplete.getId(), archived.getId(), merged.getId(), erasure.getId())).hasSize(7);
        });

        String directory = "/api/v1/clans/" + clan.getId() + "/anniversaries";
        send(pendingManager, "GET", directory + "?year=2023", null, 404);

        // 2023 has lunar leap month 2: leapProfile produces regular + leap occurrence; primary (lunar 12/30/2022) falls in 2023-01-21.
        JsonNode owner2023 = send(owner, "GET", directory + "?year=2023&size=20", null, 200).path("data");
        assertThat(owner2023.path("totalElements").longValue()).isEqualTo(3);

        JsonNode manager2023 = send(manager, "GET", directory + "?year=2023&size=20", null, 200).path("data");
        assertThat(manager2023.path("totalElements").longValue()).isEqualTo(3);
        assertThat(manager2023.toString()).doesNotContain("Đặng Thị Riêng");

        // 2024 is leap year so restricted solar 29/2 appears ONLY to owner, not manager or member.
        JsonNode owner2024 = send(owner, "GET", directory + "?year=2024&month=2&size=20", null, 200).path("data");
        assertThat(owner2024.at("/content/0/fullName").asText()).isEqualTo("Đặng Văn Nguyên");
        assertThat(owner2024.at("/content/0/occurrenceYear").intValue()).isEqualTo(2023);
        assertThat(owner2024.at("/content/0/solarDate").asText()).isEqualTo("2024-02-09");
        assertThat(owner2024.at("/content/1/fullName").asText()).isEqualTo("Đặng Thị Riêng");
        assertThat(owner2024.at("/content/1/solarDate").asText()).isEqualTo("2024-02-29");
        assertThat(send(manager, "GET", directory + "?year=2024&month=2&size=20", null, 200)
                .path("data").path("totalElements").longValue()).isEqualTo(1);

        // Create draft for 2023 occurrence (lunar 12/30 of occurrenceYear=2023 -> solar 2024-02-09): manager sees DRAFT, member does not.
        JsonNode p2023 = send(owner, "GET", anniversary + "?year=2023", null, 200).path("data");
        long draftId = send(owner, "POST", anniversary, Map.of(
                "year", 2023, "time", "08:00:00", "name", "Giỗ cụ Đặng",
                "expectedTreeVersion", p2023.path("treeVersion").longValue(),
                "expectedMemberVersion", p2023.path("memberVersion").longValue()), 200).at("/data/0/id").longValue();
        JsonNode mgrRow = send(manager, "GET", directory + "?year=2024&month=2", null, 200).at("/data/content/0");
        assertThat(mgrRow.path("creationStatus").asText()).isEqualTo("CREATED");
        assertThat(mgrRow.path("eventId").longValue()).isEqualTo(draftId);
        assertThat(mgrRow.path("eventStatus").asText()).isEqualTo("DRAFT");
        JsonNode memRow = send(reader, "GET", directory + "?year=2024&month=2", null, 200).at("/data/content/0");
        assertThat(memRow.path("creationStatus").asText()).isEqualTo("NOT_VISIBLE_OR_NOT_CREATED");
        assertThat(memRow.path("eventId").isNull() || memRow.path("eventId").isMissingNode()).isTrue();

        // Vietnamese search (diacritic & đ/Đ folding) + range + pagination.
        // MockMvc String URI templates encode percent signs again. Pass the already-encoded
        // HTTP URI directly, and separately exercise the decoded servlet parameter path.
        var encoded = mvc.perform(get(URI.create(directory
                        + "?year=2024&search=dang%20van&from=2024-02-01&to=2024-02-29"))
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isOk()).andReturn();
        JsonNode searched = json.readTree(encoded.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data");
        assertThat(searched.path("totalElements").longValue()).isEqualTo(1);
        assertThat(searched.at("/content/0/fullName").asText()).isEqualTo("Đặng Văn Nguyên");
        var decoded = mvc.perform(get(directory).param("year", "2024").param("search", "dang van")
                        .param("from", "2024-02-01").param("to", "2024-02-29")
                        .header("Authorization", bearer(reader)))
                .andExpect(status().isOk()).andReturn();
        assertThat(json.readTree(decoded.getResponse().getContentAsString(StandardCharsets.UTF_8)).path("data"))
                .isEqualTo(searched);

        JsonNode page1 = send(manager, "GET", directory + "?year=2023&page=1&size=2", null, 200).path("data");
        assertThat(page1.path("totalElements").longValue()).isEqualTo(3);
        assertThat(page1.path("totalPages").intValue()).isEqualTo(2);
        assertThat(page1.path("last").booleanValue()).isTrue();
        assertThat(page1.path("content")).hasSize(1);
    }

    @Test
    void directoryHandlesLargeTreeQuicklyWithBatchedQueries() throws Exception {
        tx(() -> {
            List<FamilyMember> batch = new ArrayList<>();
            for (int i = 0; i < 600; i++) {
                batch.add(FamilyMember.builder()
                        .familyTree(tree)
                        .fullName("Thành viên giỗ " + i)
                        .lifeStatus(LifeStatus.DECEASED)
                        .visibility(GenealogyVisibility.MEMBERS_ONLY)
                        .deathAnniversary(GenealogyDate.builder()
                                .calendar(GenealogyCalendar.LUNAR)
                                .precision(DatePrecision.DAY)
                                .qualifier(DateQualifier.EXACT)
                                .month((i % 12) + 1)
                                .day((i % 28) + 1)
                                .leapMonth(false)
                                .build())
                        .build());
            }
            members.saveAllAndFlush(batch);
        });
        long started = System.nanoTime();
        JsonNode page = send(reader, "GET", "/api/v1/clans/" + clan.getId()
                + "/anniversaries?year=2025&page=0&size=50", null, 200).path("data");
        long elapsedMs = (System.nanoTime() - started) / 1_000_000L;
        assertThat(page.path("totalElements").longValue()).isBetween(550L, 650L);
        assertThat(page.path("content")).hasSize(50);
        assertThat(elapsedMs).isLessThan(10_000L);
    }
}
