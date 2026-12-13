package com.company.project.module.familytree.controller;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FamilyRelationshipDecisionIntegrationTest extends GenealogyTestFixture {
    private static final String OVERLAP = "PARTNERSHIP_PERIODS_MAY_OVERLAP";
    private static final String AGE = "UNUSUAL_BIOLOGICAL_PARENT_AGE_REVIEW_SOURCE";

    @Autowired
    private FamilyRelationshipRepository relationships;
    @Autowired
    private FamilyRelationshipInvariantService invariants;
    @Autowired
    private ClanRoleRepository roles;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transactionManager;

    private User owner;
    private User reader;
    private User outsider;
    private Clan clan;
    private Clan foreignClan;
    private FamilyTree tree;
    private FamilyTree secondTree;
    private FamilyTree foreignTree;
    private FamilyMember a;
    private FamilyMember b;
    private FamilyMember child;
    private FamilyMember d;
    private FamilyMember secondTreeParent;
    private FamilyMember foreignMember;
    private long foreignEdgeId;

    @BeforeEach
    void setUpDecisionFacts() throws Exception {
        owner = newUser();
        reader = newUser();
        outsider = newUser();
        clan = newClan(owner);
        foreignClan = newClan(outsider);
        tree = newTree(clan);
        secondTree = newTree(clan);
        foreignTree = newTree(foreignClan);
        memberRole(reader, clan, ClanRoleType.CLAN_MEMBER);
        memberRole(outsider, foreignClan, ClanRoleType.CLAN_ADMINISTRATOR);
        a = newMember(tree, "Recorded parent A");
        b = newMember(tree, "Recorded parent B");
        child = newMember(tree, "Recorded child");
        d = newMember(tree, "Another recorded person");
        secondTreeParent = newMember(secondTree, "Parent from another tree");
        foreignMember = newMember(foreignTree, "Protected foreign parent");
        var foreignChild = newMember(foreignTree, "Protected foreign child");
        var foreignBody = parent(foreignMember, foreignChild, "ADOPTIVE", "UNSPECIFIED", null);
        foreignEdgeId = send(post(treeRoute(foreignTree)), outsider, foreignBody, 201)
                .path("data").path("id").asLong();
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("partnershipPeriods")
    void partnershipWarningsRespectSourceBoundsWithoutInventingExactDates(String name,
            GenealogyDate firstStart, GenealogyDate firstEnd,
            GenealogyDate nextStart, GenealogyDate nextEnd, boolean overlap) throws Exception {
        var firstBody = partnership(a, b, "SPOUSE", "first-source");
        firstBody.put("validFrom", firstStart);
        firstBody.put("validUntil", firstEnd);
        var first = create(treeRoute(tree), firstBody, 1);
        var nextBody = partnership(b, child, "PARTNER", "second-source");
        nextBody.put("validFrom", nextStart);
        nextBody.put("validUntil", nextEnd);
        var next = create(treeRoute(tree), nextBody, 1);
        assertWarnings(next, overlap ? List.of(OVERLAP) : List.of());
        assertReadWarnings(treeRoute(tree), first.path("id").asLong(), overlap ? List.of(OVERLAP) : List.of());
        assertReadWarnings(treeRoute(tree), next.path("id").asLong(), overlap ? List.of(OVERLAP) : List.of());
        assertThat(next.path("validFrom")).isEqualTo(json.valueToTree(nextStart));
        assertThat(next.path("validUntil")).isEqualTo(json.valueToTree(nextEnd));
    }

    static Stream<Arguments> partnershipPeriods() {
        return Stream.of(
                Arguments.of("earlier episode ended", day(1980), day(1990), day(1991), null, false),
                Arguments.of("new source describes older episode", day(2000), null, day(1980), day(1999), false),
                Arguments.of("shared boundary remains possible overlap", day(1980), day(2000), day(2000), null, true),
                Arguments.of("known intervals overlap", day(1980), day(2001), day(2000), day(2010), true),
                Arguments.of("next start unknown", day(1980), day(1990), null, day(2000), true),
                Arguments.of("approximate end has no upper bound", day(1980), qualifiedYear(1990, DateQualifier.APPROXIMATE), day(1991), null, true),
                Arguments.of("before start has no lower bound", day(1980), day(1990), qualifiedYear(2000, DateQualifier.BEFORE), null, true),
                Arguments.of("end source absent", day(1980), null, day(1991), null, true),
                Arguments.of("year precision proves separation", day(1980), qualifiedYear(1990, DateQualifier.EXACT), day(1991), null, false),
                Arguments.of("one-sided range bounds prove separation", day(1980), range(null, LocalDate.of(1990, 12, 31)), range(LocalDate.of(1991, 1, 1), null), null, false));
    }

    @ParameterizedTest
    @CsvSource({"0,1,1,2", "1,2,0,1", "0,2,1,2"})
    void canonicalEndpointPositionsStillIdentifyTheSharedPartner(int firstFrom, int firstTo,
            int nextFrom, int nextTo) throws Exception {
        List<FamilyMember> people = List.of(a, b, child);
        create(treeRoute(tree), partnership(people.get(firstFrom), people.get(firstTo), "SPOUSE", "record-one"), 1);
        var created = create(treeRoute(tree), partnership(people.get(nextFrom), people.get(nextTo), "PARTNER", "record-two"), 1);
        assertWarnings(created, List.of(OVERLAP));
        assertThat(created.path("fromMemberId").asLong()).isEqualTo(people.get(nextFrom).getId());
        assertThat(created.path("toMemberId").asLong()).isEqualTo(people.get(nextTo).getId());
        assertReadWarnings(treeRoute(tree), created.path("id").asLong(), List.of(OVERLAP));
    }

    @ParameterizedTest
    @ValueSource(strings = {"DISJOINT_COUPLE", "PARENT_SOURCE"})
    void unrelatedCouplesAndParentFactsDoNotProducePartnershipWarnings(String scenario) throws Exception {
        if (scenario.equals("DISJOINT_COUPLE")) {
            create(treeRoute(tree), partnership(a, d, "SPOUSE", "unrelated-couple"), 1);
        } else {
            create(treeRoute(tree), parent(a, b, "ADOPTIVE", "UNSPECIFIED", null), 1);
        }
        var created = create(treeRoute(tree), partnership(b, child, "PARTNER", "current-couple"), 1);
        assertWarnings(created, List.of());
        assertReadWarnings(treeRoute(tree), created.path("id").asLong(), List.of());
    }

    @ParameterizedTest
    @EnumSource(value = RelationshipStatus.class, names = {"PROPOSED", "DISPUTED", "REJECTED"})
    void unacceptedBiologicalSourceDoesNotCreateACounterpartOrBecomeReaderVisible(RelationshipStatus state)
            throws Exception {
        create(treeRoute(tree), partnership(a, b, "SPOUSE", "recorded-parents"), 1);
        var body = parent(a, child, "BIOLOGICAL", "FATHER", b.getId());
        body.put("status", state.name());
        var created = create(treeRoute(tree), body, 1);
        assertThat(created.path("status").asText()).isEqualTo(state.name());
        var persisted = edgeRow(created.path("id").asLong());
        assertThat(persisted.get("canonical_key")).isNull();
        assertThat(parentRows(child.getId())).hasSize(1);
        var before = protectedState();
        assertError(send(get(treeRoute(tree) + "/" + created.path("id").asLong()), reader, null, 404),
                "RESOURCE_NOT_FOUND", "FamilyRelationship not found: " + created.path("id").asLong());
        var listed = send(get(treeRoute(tree)), reader, null, 200).path("data");
        assertThat(listed.path("totalElements").asInt()).isEqualTo(1);
        assertThat(listed.path("content").get(0).path("relationshipType").asText()).isEqualTo("SPOUSE");
        assertThat(send(get(treeRoute(tree) + "/" + created.path("id").asLong()), owner, null, 200)
                .path("data").path("status").asText()).isEqualTo(state.name());
        assertThat(protectedState()).isEqualTo(before);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("parentBirthBounds")
    void unusualParentAgeRequiresBothSourceBoundsAndRemainsAnOwnerWarning(String name,
            GenealogyDate parentBirth, GenealogyDate childBirth, boolean warn) throws Exception {
        a.setBirthDate(parentBirth);
        a = members.saveAndFlush(a);
        child.setBirthDate(childBirth);
        child = members.saveAndFlush(child);
        create(treeRoute(tree), partnership(a, b, "SPOUSE", "age-source-parents"), 1);
        var created = create(treeRoute(tree), parent(a, child, "BIOLOGICAL", "FATHER", b.getId()), 2);
        assertWarnings(created, warn ? List.of(AGE) : List.of());
        assertReadWarnings(treeRoute(tree), created.path("id").asLong(), warn ? List.of(AGE) : List.of());
        assertThat(parentRows(child.getId())).hasSize(2);
        assertThat(members.findById(a.getId()).orElseThrow().getBirthDate())
                .usingRecursiveComparison().isEqualTo(parentBirth);
        assertThat(members.findById(child.getId()).orElseThrow().getBirthDate())
                .usingRecursiveComparison().isEqualTo(childBirth);
    }

    static Stream<Arguments> parentBirthBounds() {
        return Stream.of(
                Arguments.of("certain age over seventy", day(1900), day(1971), true),
                Arguments.of("seventy is within reference range", day(1900), day(1970), false),
                Arguments.of("twelve is within reference range", day(1900), day(1912), false),
                Arguments.of("parent lower bound missing", range(null, LocalDate.of(1900, 1, 1)), day(1971), false),
                Arguments.of("child upper bound missing", day(1900), range(LocalDate.of(1971, 1, 1), null), false),
                Arguments.of("year precision includes age seventy", qualifiedYear(1900, DateQualifier.EXACT), qualifiedYear(1971, DateQualifier.EXACT), false));
    }

    @ParameterizedTest
    @CsvSource({"TREE,PARENT", "TREE,CHILD", "CLAN,PARENT", "CLAN,CHILD"})
    void otherParentMustBeDistinctFromBothRecordedEndpoints(String scope, String duplicate) throws Exception {
        create(treeRoute(tree), partnership(a, b, "SPOUSE", "distinct-parents"), 1);
        var body = parent(a, child, "BIOLOGICAL", "FATHER", duplicate.equals("PARENT") ? a.getId() : child.getId());
        reject(route(scope), false, body, 400, "BAD_REQUEST", "Other parent must be distinct from child and parent");
    }

    @ParameterizedTest
    @CsvSource({"TREE,MISSING", "TREE,OTHER_TREE", "TREE,FOREIGN_CLAN", "CLAN,MISSING", "CLAN,FOREIGN_CLAN"})
    void otherParentLookupCannotCrossTheAuthorizedScope(String scope, String missing) throws Exception {
        Long otherId = switch (missing) {
            case "OTHER_TREE" -> secondTreeParent.getId();
            case "FOREIGN_CLAN" -> foreignMember.getId();
            default -> Long.MAX_VALUE;
        };
        var body = parent(a, child, "BIOLOGICAL", "FATHER", otherId);
        reject(route(scope), false, body, 404, "RESOURCE_NOT_FOUND", "FamilyMember not found: " + otherId);
    }

    @ParameterizedTest
    @CsvSource({"TREE,CREATE", "TREE,PATCH", "CLAN,CREATE", "CLAN,PATCH"})
    void unknownOriginCannotCreateOrReplaceARelationship(String scope, String operation) throws Exception {
        var created = create(route(scope), parent(a, child, "ADOPTIVE", "FATHER", null), 1);
        if (operation.equals("CREATE")) {
            var body = parent(a, b, "ADOPTIVE", "FATHER", null);
            body.put("fromMemberId", Long.MAX_VALUE);
            reject(route(scope), false, body, 404, "RESOURCE_NOT_FOUND", "FamilyMember not found: " + Long.MAX_VALUE);
        } else {
            reject(route(scope) + "/" + created.path("id").asLong(), true,
                    Map.of("expectedVersion", 0, "fromMemberId", Long.MAX_VALUE),
                    404, "RESOURCE_NOT_FOUND", "FamilyMember not found: " + Long.MAX_VALUE);
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"SPOUSE", "PARTNER"})
    void acceptedPartnershipsWithOtherPeopleCannotAuthorizeTheRequestedParents(String type) throws Exception {
        create(treeRoute(tree), partnership(a, d, type, "first-other-person"), 1);
        create(treeRoute(tree), partnership(b, d, type, "second-other-person"), 1);
        create(treeRoute(tree), parent(a, b, "ADOPTIVE", "UNSPECIFIED", null), 1);
        reject(treeRoute(tree), false, parent(a, child, "BIOLOGICAL", "FATHER", b.getId()), 400,
                "BAD_REQUEST", "Biological child requires an accepted spouse/partner relationship between the parents");
    }

    @Test
    void anExistingOtherParentFactIsRetainedWithoutCreatingADuplicate() throws Exception {
        create(treeRoute(tree), partnership(a, b, "SPOUSE", "existing-fact-parents"), 1);
        var existing = historicalBiologicalParent(a, child, ParentRole.FATHER);
        var before = edgeRow(existing.getId());
        var created = create(treeRoute(tree), parent(b, child, "BIOLOGICAL", "MOTHER", a.getId()), 1);
        assertThat(edgeRow(existing.getId())).isEqualTo(before);
        assertThat(parentRows(child.getId())).extracting(row -> row.get("id"))
                .containsExactly(existing.getId(), created.path("id").asLong());
        assertParent(created.path("id").asLong(), b, child, "MOTHER", "Recorded family source");
    }

    @Test
    void anotherChildsParentFactDoesNotSuppressTheRequiredCounterpart() throws Exception {
        create(treeRoute(tree), partnership(a, b, "SPOUSE", "two-child-parents"), 1);
        var siblingFact = historicalBiologicalParent(a, d, ParentRole.FATHER);
        var before = edgeRow(siblingFact.getId());
        var created = create(treeRoute(tree), parent(b, child, "BIOLOGICAL", "MOTHER", a.getId()), 2);
        assertThat(edgeRow(siblingFact.getId())).isEqualTo(before);
        var parents = parentRows(child.getId());
        assertThat(parents).hasSize(2);
        assertParent(created.path("id").asLong(), b, child, "MOTHER", "Recorded family source");
        long counterpartId = parents.stream().filter(row -> number(row, "from_member_id") == a.getId())
                .mapToLong(row -> number(row, "id")).findFirst().orElseThrow();
        assertParent(counterpartId, a, child, "FATHER", "Recorded family source");
    }

    @ParameterizedTest
    @CsvSource({"MOTHER,FATHER", "UNSPECIFIED,UNSPECIFIED"})
    void reverseCanonicalParentPairCreatesTheExactCounterpartInItsOwnTree(String role, String otherRole)
            throws Exception {
        create(clanRoute(), partnership(a, secondTreeParent, "SPOUSE", "cross-tree-parents"), 1);
        var body = parent(secondTreeParent, child, "BIOLOGICAL", role, a.getId());
        body.put("description", "Synthetic attested parentage");
        var created = create(clanRoute(), body, 2);
        assertThat(created.path("familyTreeId").asLong()).isEqualTo(secondTree.getId());
        assertParent(created.path("id").asLong(), secondTreeParent, child, role, "Recorded family source");
        var parents = parentRows(child.getId());
        assertThat(parents).hasSize(2);
        long counterpartId = parents.stream().filter(row -> number(row, "from_member_id") == a.getId())
                .mapToLong(row -> number(row, "id")).findFirst().orElseThrow();
        assertParent(counterpartId, a, child, otherRole, "Recorded family source");
        assertThat(edgeRow(counterpartId).get("description")).isEqualTo("Synthetic attested parentage");
        assertReadWarnings(clanRoute(), created.path("id").asLong(), List.of());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PARENT_CONFLICT", "PARENT_DATE_CONFLICT", "MEMBER_ARCHIVED"})
    void automaticCounterpartFailureRollsBackThePrimaryFactAuditAndTreeChanges(String conflict) throws Exception {
        create(treeRoute(tree), partnership(a, b, "SPOUSE", "atomic-parent-pair"), 1);
        if (conflict.equals("PARENT_CONFLICT")) {
            historicalBiologicalParent(d, child, ParentRole.FATHER);
        } else if (conflict.equals("PARENT_DATE_CONFLICT")) {
            a.setBirthDate(day(2001));
            a = members.saveAndFlush(a);
            b.setBirthDate(day(1970));
            b = members.saveAndFlush(b);
            child.setBirthDate(day(2000));
            child = members.saveAndFlush(child);
        } else {
            a.setArchived(true);
            a = members.saveAndFlush(a);
        }
        String message = switch (conflict) {
            case "PARENT_CONFLICT" -> "An accepted biological parent already has this role";
            case "PARENT_DATE_CONFLICT" -> "Parent must be older than child";
            default -> "Relationship endpoint is archived";
        };
        reject(treeRoute(tree), false, parent(b, child, "BIOLOGICAL", "MOTHER", a.getId()),
                409, conflict, message);
    }

    @ParameterizedTest
    @ValueSource(strings = {"GET", "PATCH"})
    void aForeignClanFactCannotBeAddressedThroughAnAuthorizedClanRoute(String operation) throws Exception {
        String path = clanRoute() + "/" + foreignEdgeId;
        if (operation.equals("GET")) {
            var before = protectedState();
            for (User caller : List.of(owner, reader)) {
                assertError(send(get(path), caller, null, 404), "RESOURCE_NOT_FOUND",
                        "FamilyRelationship not found: " + foreignEdgeId);
            }
            assertThat(protectedState()).isEqualTo(before);
        } else {
            reject(path, true, Map.of("expectedVersion", 0, "status", "DISPUTED"), 404,
                    "RESOURCE_NOT_FOUND", "FamilyRelationship not found: " + foreignEdgeId);
        }
    }

    private void memberRole(User user, Clan target, ClanRoleType code) {
        ClanRole role = roles.saveAndFlush(ClanRole.builder().clan(target).code(code)
                .name("Recorded authority role").build());
        memberships.saveAndFlush(ClanMembership.builder().user(user).clan(target).role(role)
                .status(MembershipStatus.ACTIVE).build());
    }

    private static GenealogyDate day(int year) {
        return GenealogyDate.exact(LocalDate.of(year, 1, 1));
    }

    private static GenealogyDate qualifiedYear(int year, DateQualifier qualifier) {
        return GenealogyDate.builder().calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.YEAR)
                .qualifier(qualifier).year(year).build();
    }

    private static GenealogyDate range(LocalDate start, LocalDate end) {
        return GenealogyDate.builder().calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.UNKNOWN)
                .qualifier(DateQualifier.RANGE).rangeStart(start).rangeEnd(end).build();
    }

    private Map<String, Object> base(FamilyMember from, FamilyMember to, String type) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("fromMemberId", from.getId());
        body.put("toMemberId", to.getId());
        body.put("relationshipType", type);
        body.put("sourceNote", "Recorded family source");
        body.put("visibility", "MEMBERS_ONLY");
        return body;
    }

    private Map<String, Object> partnership(FamilyMember from, FamilyMember to, String type, String episode) {
        var body = base(from, to, type);
        body.put("partnershipState", "ACTIVE");
        body.put("episode", episode);
        return body;
    }

    private Map<String, Object> parent(FamilyMember from, FamilyMember to, String kind, String role, Long otherId) {
        var body = base(from, to, "PARENT_CHILD");
        body.put("parentageKind", kind);
        body.put("parentRole", role);
        if (otherId != null) {
            body.put("otherParentId", otherId);
        }
        return body;
    }

    /** A valid accepted source imported without an inferred second parent. No impossible DB rows. */
    private FamilyRelationship historicalBiologicalParent(FamilyMember from, FamilyMember to, ParentRole role) {
        return new TransactionTemplate(transactionManager).execute(transaction -> {
            var fact = FamilyRelationship.builder().familyTree(trees.getReferenceById(from.getFamilyTree().getId()))
                    .fromMember(members.getReferenceById(from.getId())).toMember(members.getReferenceById(to.getId()))
                    .relationshipType(RelationshipType.PARENT_CHILD).parentageKind(ParentageKind.BIOLOGICAL)
                    .parentRole(role).status(RelationshipStatus.ACCEPTED).visibility(GenealogyVisibility.MEMBERS_ONLY)
                    .sourceNote("Existing imported parent source").build();
            invariants.validate(fact);
            return relationships.saveAndFlush(fact);
        });
    }

    private String route(String scope) {
        return scope.equals("CLAN") ? clanRoute() : treeRoute(tree);
    }

    private String clanRoute() {
        return "/api/v1/clans/" + clan.getId() + "/relationships";
    }

    private String treeRoute(FamilyTree target) {
        return "/api/v1/family-trees/" + target.getId() + "/relationships";
    }

    private JsonNode send(MockHttpServletRequestBuilder request, User caller, Object body, int expected)
            throws Exception {
        request.header("Authorization", bearer(caller));
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body));
        }
        var response = mvc.perform(request).andExpect(status().is(expected)).andReturn().getResponse();
        return json.readTree(response.getContentAsByteArray());
    }

    private JsonNode create(String path, Map<String, Object> body, int expectedRows) throws Exception {
        var before = protectedState();
        assertError(send(post(path), reader, body, 403), "ACCESS_DENIED",
                "Clan management is unavailable for this account");
        assertError(send(post(path), outsider, body, 403), "ACCESS_DENIED",
                "Clan management is unavailable for this account");
        assertThat(protectedState()).isEqualTo(before);
        var data = send(post(path), owner, body, 201).path("data");
        assertThat(data.path("id").asLong()).isPositive();
        assertThat(data.path("version").asLong()).isZero();
        assertThat(data.path("relationshipType").asText()).isEqualTo(body.get("relationshipType"));
        assertThat(data.path("sourceNote").asText()).isEqualTo(body.get("sourceNote"));
        assertCreatedState(before, expectedRows);
        return data;
    }

    private void reject(String path, boolean update, Object body, int status,
            String code, String message) throws Exception {
        var before = protectedState();
        for (User caller : List.of(reader, outsider)) {
            assertError(send(update ? patch(path) : post(path), caller, body, 403),
                    "ACCESS_DENIED", "Clan management is unavailable for this account");
            assertThat(protectedState()).isEqualTo(before);
        }
        assertError(send(update ? patch(path) : post(path), owner, body, status), code, message);
        assertThat(protectedState()).isEqualTo(before);
    }

    private void assertError(JsonNode body, String code, String message) {
        assertThat(body.path("errorCode").asText()).isEqualTo(code);
        assertThat(body.path("message").asText()).isEqualTo(message);
        assertThat(body.path("data").isMissingNode()).isTrue();
    }

    private void assertWarnings(JsonNode data, List<String> expected) {
        assertThat(data.path("warnings")).isEqualTo(json.valueToTree(expected));
    }

    private void assertReadWarnings(String path, long id, List<String> ownerWarnings) throws Exception {
        var before = protectedState();
        assertWarnings(send(get(path + "/" + id), owner, null, 200).path("data"), ownerWarnings);
        assertWarnings(send(get(path + "/" + id), reader, null, 200).path("data"), List.of());
        assertThat(send(get(path + "/" + id), outsider, null, 404).path("errorCode").asText())
                .isEqualTo("RESOURCE_NOT_FOUND");
        assertThat(protectedState()).isEqualTo(before);
    }

    private void assertParent(long id, FamilyMember from, FamilyMember to, String role, String note) {
        var row = edgeRow(id);
        assertThat(number(row, "family_tree_id")).isEqualTo(from.getFamilyTree().getId());
        assertThat(number(row, "from_member_id")).isEqualTo(from.getId());
        assertThat(number(row, "to_member_id")).isEqualTo(to.getId());
        assertThat(number(row, "version")).isZero();
        assertThat(row.get("relationship_type")).isEqualTo("PARENT_CHILD");
        assertThat(row.get("parentage_kind")).isEqualTo("BIOLOGICAL");
        assertThat(row.get("parent_role")).isEqualTo(role);
        assertThat(row.get("status")).isEqualTo("ACCEPTED");
        assertThat(row.get("visibility")).isEqualTo("MEMBERS_ONLY");
        assertThat(row.get("source_note")).isEqualTo(note);
        assertThat(row.get("canonical_key")).isEqualTo("PARENT_CHILD:" + from.getId() + ":" + to.getId() + ":BIOLOGICAL");
        assertThat(row.get("episode")).isNull();
        assertThat(row.get("partnership_state")).isNull();
    }

    private Map<String, Object> edgeRow(long id) {
        return jdbc.queryForMap("select * from family_relationships where id=?", id);
    }

    private List<Map<String, Object>> parentRows(long childId) {
        return jdbc.queryForList("select * from family_relationships where to_member_id=? "
                + "and relationship_type='PARENT_CHILD' order by id", childId);
    }

    private long number(Map<String, Object> row, String column) {
        return ((Number) row.get(column)).longValue();
    }

    private Map<String, List<Map<String, Object>>> protectedState() {
        Map<String, List<Map<String, Object>>> state = new LinkedHashMap<>();
        state.put("clans", jdbc.queryForList("select * from clans where id in (?, ?) order by id", clan.getId(), foreignClan.getId()));
        state.put("memberships", jdbc.queryForList("select * from clan_memberships where clan_id in (?, ?) order by id", clan.getId(), foreignClan.getId()));
        state.put("roles", jdbc.queryForList("select * from clan_roles where clan_id in (?, ?) order by id", clan.getId(), foreignClan.getId()));
        state.put("members", treeRows("family_members", "family_tree_id"));
        state.put("trees", treeRows("family_trees", "id"));
        state.put("relationships", treeRows("family_relationships", "family_tree_id"));
        state.put("histories", treeRows("modification_histories", "family_tree_id"));
        return state;
    }

    private List<Map<String, Object>> treeRows(String table, String treeColumn) {
        return jdbc.queryForList("select * from " + table + " where " + treeColumn
                + " in (?, ?, ?) order by id", tree.getId(), secondTree.getId(), foreignTree.getId());
    }

    private void assertCreatedState(Map<String, List<Map<String, Object>>> before, int expectedRows)
            throws Exception {
        var after = protectedState();
        for (String unchanged : List.of("clans", "memberships", "roles", "members")) {
            assertThat(after.get(unchanged)).as(unchanged).isEqualTo(before.get(unchanged));
        }
        var oldRelationships = before.get("relationships");
        var allRelationships = after.get("relationships");
        assertThat(allRelationships).hasSize(oldRelationships.size() + expectedRows).containsAll(oldRelationships);
        Set<Long> oldIds = new HashSet<>();
        oldRelationships.forEach(row -> oldIds.add(number(row, "id")));
        var written = allRelationships.stream().filter(row -> !oldIds.contains(number(row, "id"))).toList();
        assertThat(written).hasSize(expectedRows);
        var oldHistory = before.get("histories");
        var newHistory = after.get("histories");
        assertThat(newHistory).hasSize(oldHistory.size() + expectedRows).containsAll(oldHistory);
        Set<Long> oldHistoryIds = new HashSet<>();
        oldHistory.forEach(row -> oldHistoryIds.add(number(row, "id")));
        var appended = newHistory.stream().filter(row -> !oldHistoryIds.contains(number(row, "id"))).toList();
        Set<Long> touchedTrees = new HashSet<>();
        for (var row : written) {
            long id = number(row, "id");
            var matching = appended.stream().filter(history -> number(history, "entity_id") == id).toList();
            assertThat(matching).hasSize(1);
            var history = matching.get(0);
            assertThat(number(history, "actor_id")).isEqualTo(owner.getId());
            assertThat(number(history, "family_tree_id")).isEqualTo(number(row, "family_tree_id"));
            assertThat(history.get("action_type")).isEqualTo("CREATE");
            assertThat(history.get("entity_type")).isEqualTo("RELATIONSHIP");
            assertThat(history.get("old_value")).isNull();
            assertThat(json.readTree(history.get("new_value").toString())).isEqualTo(json.readTree("{\"version\":0}"));
            for (String endpoint : List.of("from_member_id", "to_member_id")) {
                long memberId = number(row, endpoint);
                long treeId = before.get("members").stream().filter(member -> number(member, "id") == memberId)
                        .mapToLong(member -> number(member, "family_tree_id")).findFirst().orElseThrow();
                touchedTrees.add(treeId);
            }
        }
        for (var previous : before.get("trees")) {
            long id = number(previous, "id");
            var current = after.get("trees").stream().filter(row -> number(row, "id") == id).findFirst().orElseThrow();
            if (touchedTrees.contains(id)) {
                assertThat(number(current, "version")).isGreaterThan(number(previous, "version"));
                assertThat((Timestamp) current.get("updated_at"))
                        .isAfterOrEqualTo((Timestamp) previous.get("updated_at"));
                assertThat(withoutTreeRevision(current)).isEqualTo(withoutTreeRevision(previous));
            } else {
                assertThat(current).isEqualTo(previous);
            }
        }
    }

    private Map<String, Object> withoutTreeRevision(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        row.forEach((key, value) -> {
            if (!key.equalsIgnoreCase("version") && !key.equalsIgnoreCase("updated_at")) {
                result.put(key, value);
            }
        });
        return result;
    }
}
