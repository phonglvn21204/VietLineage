package com.company.project.module.event.controller;

import com.company.project.common.service.mail.MailService;
import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.donation.entity.Donation;
import com.company.project.module.donation.enums.DonationStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.enums.EventType;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.event.support.EventConstraintViolation;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.location.repository.LocationRepository;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.notification.entity.NotificationRule;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/** Real JWT filter and committed service transactions; fixtures are exclusively synthetic. */
@SpringBootTest
@AutoConfigureMockMvc
class EventApiIntegrationTest extends GenealogyTestFixture {
    private static final LocalDateTime START = LocalDateTime.of(2026, 11, 15, 9, 0);
    private static final String MARKER = "PRIVATE-EVENT-CONTENT-MARKER";
    @Autowired private EventRepository events;
    @Autowired private LocationRepository locations;
    @Autowired private ClanRoleRepository roles;
    @Autowired private PlatformTransactionManager transactions;
    @Autowired private EntityManager em;
    @Value("${app.jwt.secret}") private String signingSecret;
    @MockBean private TwilioVerifyClient twilio;
    @MockBean private MailService mail;
    @MockBean private GoongMapsService goong;
    @MockBean private StorageService storage;
    @MockBean private EvidenceFileStorage files;

    private User owner;
    private User reader;
    private User outsider;
    private Clan clan;
    private Clan otherClan;
    private FamilyTree tree;
    private FamilyMember member;
    private Location location;
    private String base;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        outsider = newUser();
        clan = newClan(owner);
        otherClan = newClan(outsider);
        tree = newTree(clan);
        member = newMember(tree, "Synthetic reference");
        location = locations.saveAndFlush(Location.builder().clan(clan).name("Synthetic location")
                .visibility(LocationVisibility.MEMBERS_ONLY).build());
        membership(reader, clan, MembershipStatus.ACTIVE);
        base = "/api/v1/clans/" + clan.getId() + "/events";
    }

    @AfterEach
    void noProviders() {
        verifyNoInteractions(twilio, mail, goong, storage, files);
    }

    @Test
    void createDefaultsAndScalarAllowlistUsePrincipal() throws Exception {
        JsonNode body = send(owner, "POST", base, "{\"name\":\"  X  \"}", 201);
        JsonNode data = body.get("data");
        assertThat(data.get("name").textValue()).isEqualTo("X");
        assertThat(data.get("status").textValue()).isEqualTo("DRAFT");
        assertThat(data.get("type").textValue()).isEqualTo("OTHER");
        assertThat(data.get("organizerId").longValue()).isEqualTo(owner.getId());
        assertThat(data.get("clanId").longValue()).isEqualTo(clan.getId());
        assertThat(data.get("version").longValue()).isZero();
        assertThat(data.get("timeZone").textValue()).isEqualTo("Asia/Ho_Chi_Minh");
        Set<String> allowed = Set.of("id", "clanId", "organizerId", "name", "description", "type", "status",
                "startTime", "endTime", "timeZone", "relatedMemberId", "relatedTreeId", "locationId",
                "version", "createdAt", "updatedAt");
        data.fieldNames().forEachRemaining(field -> assertThat(allowed).contains(field));
        assertThat(events.findById(data.get("id").longValue()).orElseThrow().getName()).isEqualTo("X");
    }

    @Test
    void fullLifecyclePersistsVersionsAndCancelledRemainsReadable() throws Exception {
        JsonNode created = send(owner, "POST", base, json.writeValueAsString(Map.of(
                "name", "Synthetic meeting", "description", "Synthetic notes", "type", "CLAN_MEETING",
                "startTime", START.toString() + ":00", "endTime", "2026-11-15T11:00:00",
                "relatedMemberId", member.getId(), "locationId", location.getId())), 201);
        long id = created.at("/data/id").longValue();
        String path = base + "/" + id;
        assertThat(created.at("/data/relatedTreeId").longValue()).isEqualTo(tree.getId());
        error(reader, "GET", path, null, 404, "RESOURCE_NOT_FOUND");
        JsonNode published = send(owner, "POST", path + "/publish", version(0), 200);
        assertThat(published.at("/data/status").textValue()).isEqualTo("PUBLISHED");
        assertThat(published.at("/data/version").longValue()).isEqualTo(1);
        send(reader, "GET", path, null, 200);
        JsonNode updated = send(owner, "PATCH", path, "{\"expectedVersion\":1,\"name\":\"Changed\"}", 200);
        assertThat(updated.at("/data/version").longValue()).isEqualTo(2);
        JsonNode cancelled = send(owner, "POST", path + "/cancel", version(2), 200);
        assertThat(cancelled.at("/data/status").textValue()).isEqualTo("CANCELLED");
        assertThat(cancelled.at("/data/version").longValue()).isEqualTo(3);
        assertThat(cancelled.at("/data/startTime").textValue()).isEqualTo("2026-11-15T09:00:00");
        assertThat(cancelled.at("/data/relatedMemberId").longValue()).isEqualTo(member.getId());
        send(reader, "GET", path, null, 200);
        Event saved = events.findById(id).orElseThrow();
        assertThat(saved.getVersion()).isEqualTo(3);
        assertThat(saved.getStatus()).isEqualTo(EventStatus.CANCELLED);
    }

    @Test
    void aclFiltersBeforePagingAndCountIncludingEventsWithoutReferences() throws Exception {
        event(clan, EventStatus.DRAFT, MARKER, START.minusDays(1));
        Event published = event(clan, EventStatus.PUBLISHED, "Visible first", START);
        event(clan, EventStatus.PUBLISHED, MARKER, START.minusHours(1), member, privateLocation());
        Event cancelled = event(clan, EventStatus.CANCELLED, "Visible second", START.plusDays(1));
        event(otherClan, EventStatus.PUBLISHED, MARKER, START.minusDays(2));
        JsonNode first = send(reader, "GET", base + "?size=1", null, 200);
        assertThat(first.at("/data/totalElements").longValue()).isEqualTo(2);
        assertThat(first.at("/data/totalPages").intValue()).isEqualTo(2);
        assertThat(first.at("/data/last").booleanValue()).isFalse();
        assertThat(first.at("/data/content/0/id").longValue()).isEqualTo(published.getId());
        assertThat(first.at("/data/content/0/description").isMissingNode()).isTrue();
        JsonNode second = send(reader, "GET", base + "?size=1&page=1", null, 200);
        assertThat(second.at("/data/content/0/id").longValue()).isEqualTo(cancelled.getId());
        assertThat(second.at("/data/last").booleanValue()).isTrue();
        assertThat(first.toString() + second).doesNotContain(MARKER);
        JsonNode drafts = send(reader, "GET", base + "?status=DRAFT", null, 200);
        assertThat(drafts.at("/data/content").size()).isZero();
        assertThat(drafts.at("/data/totalElements").longValue()).isZero();
        assertThat(send(owner, "GET", base, null, 200).at("/data/totalElements").longValue()).isEqualTo(4);
    }

    @ParameterizedTest
    @EnumSource(value = MembershipStatus.class, names = {"PENDING", "BANNED", "REMOVED", "INACTIVE"})
    void inactiveMembershipCannotReadOrWrite(MembershipStatus state) throws Exception {
        User user = newUser();
        membership(user, clan, state);
        Event event = event(clan, EventStatus.PUBLISHED, MARKER, START);
        error(user, "GET", base, null, 404, "RESOURCE_NOT_FOUND");
        error(user, "GET", path(event), null, 404, "RESOURCE_NOT_FOUND");
        error(user, "POST", base, "{\"name\":\"Forbidden\"}", 403, "ACCESS_DENIED");
    }

    @ParameterizedTest
    @ValueSource(strings = {"POST", "PATCH", "PUBLISH", "CANCEL", "DELETE"})
    void nonOwnersCannotWriteEvenMissingEvent(String operation) throws Exception {
        Event event = event(clan, EventStatus.DRAFT, MARKER, START);
        for (User user : new User[]{reader, outsider}) {
            for (long id : new long[]{event.getId(), Long.MAX_VALUE}) {
                String path = base + "/" + id;
                switch (operation) {
                    case "POST" -> error(user, "POST", base, "{\"name\":\"Forbidden\"}", 403, "ACCESS_DENIED");
                    case "PATCH" -> error(user, "PATCH", path, "{\"expectedVersion\":0,\"name\":\"Forbidden\"}", 403, "ACCESS_DENIED");
                    case "PUBLISH" -> error(user, "POST", path + "/publish", version(0), 403, "ACCESS_DENIED");
                    case "CANCEL" -> error(user, "POST", path + "/cancel", version(0), 403, "ACCESS_DENIED");
                    case "DELETE" -> error(user, "DELETE", path + "?expectedVersion=0", null, 403, "ACCESS_DENIED");
                    default -> throw new AssertionError("Unknown operation");
                }
            }
        }
        unchanged(event);
    }

    @ParameterizedTest
    @EnumSource(value = ClanRoleType.class, names = {"CLAN_ADMINISTRATOR", "CLAN_MANAGER"})
    void persistedActiveManagerCanManageButAdministratorAndOrganizerAloneCannot(ClanRoleType roleType) throws Exception {
        ClanRole role = roles.saveAndFlush(ClanRole.builder().clan(clan).name("Synthetic role").code(roleType).build());
        var membership = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
        membership.setRole(role);
        memberships.saveAndFlush(membership);
        Event event = event(clan, EventStatus.DRAFT, MARKER, START);
        event.setOrganizer(reader);
        event = events.saveAndFlush(event);
        if (roleType == ClanRoleType.CLAN_MANAGER) {
            // Management is granted by the persisted active membership, not organizer identity.
            assertThat(send(reader, "GET", path(event), null, 200).at("/data/status").asText())
                    .isEqualTo("DRAFT");
            assertThat(send(reader, "POST", path(event) + "/publish", version(event.getVersion()), 200)
                    .at("/data/status").asText()).isEqualTo("PUBLISHED");
        } else {
            error(reader, "POST", path(event) + "/publish", version(event.getVersion()), 403, "ACCESS_DENIED");
            error(reader, "GET", path(event), null, 404, "RESOURCE_NOT_FOUND");
            unchanged(event);
        }
    }

    @Test
    void ownerWithoutMembershipCanManageAndLegacyClanFailsClosed() throws Exception {
        assertThat(memberships.existsByUserIdAndClanIdAndStatus(owner.getId(), clan.getId(), MembershipStatus.ACTIVE)).isFalse();
        send(owner, "POST", base, "{\"name\":\"Owner draft\"}", 201);
        Clan legacy = newClan(null);
        membership(owner, legacy, MembershipStatus.ACTIVE);
        String legacyBase = "/api/v1/clans/" + legacy.getId() + "/events";
        error(owner, "GET", legacyBase, null, 404, "RESOURCE_NOT_FOUND");
        error(owner, "POST", legacyBase, "{\"name\":\"Forbidden\"}", 403, "ACCESS_DENIED");
        error(owner, "GET", "/api/v1/clans/" + Long.MAX_VALUE + "/events", null, 404, "RESOURCE_NOT_FOUND");
    }

    @Test
    void crossClanIdsAreIndistinguishableFromMissing() throws Exception {
        Event foreign = event(otherClan, EventStatus.PUBLISHED, MARKER, START);
        JsonNode missing = error(owner, "GET", base + "/" + Long.MAX_VALUE, null, 404, "RESOURCE_NOT_FOUND");
        JsonNode cross = error(owner, "GET", path(foreign), null, 404, "RESOURCE_NOT_FOUND");
        assertThat(cross.get("message")).isEqualTo(missing.get("message"));
        error(owner, "PATCH", path(foreign), "{\"expectedVersion\":0,\"name\":\"Forbidden\"}", 404, "RESOURCE_NOT_FOUND");
    }

    @Test
    void membershipIsRecheckedForAlreadyIssuedToken() throws Exception {
        Event event = event(clan, EventStatus.PUBLISHED, "Visible", START);
        String token = bearer(reader);
        perform("GET", path(event), null, token, 200);
        var membership = memberships.findByUserIdAndClanId(reader.getId(), clan.getId()).orElseThrow();
        membership.setStatus(MembershipStatus.BANNED);
        memberships.saveAndFlush(membership);
        assertThat(perform("GET", path(event), null, token, 404).toString()).doesNotContain("Visible");
    }

    @Test
    void outsiderReadsAreDeniedWithoutEventOrCount() throws Exception {
        Event event = event(clan, EventStatus.PUBLISHED, MARKER, START);
        error(outsider, "GET", base, null, 404, "RESOURCE_NOT_FOUND");
        error(outsider, "GET", path(event), null, 404, "RESOURCE_NOT_FOUND");
    }

    @ParameterizedTest
    @ValueSource(strings = {"patch", "publish", "cancel", "delete"})
    void staleMutationCannotOverwriteCurrentData(String operation) throws Exception {
        Event event = event(clan, EventStatus.DRAFT, "Original", START);
        send(owner, "PATCH", path(event), "{\"expectedVersion\":0,\"name\":\"Current\"}", 200);
        switch (operation) {
            case "patch" -> error(owner, "PATCH", path(event), "{\"expectedVersion\":0,\"name\":\"Changed\"}", 409, "EVENT_VERSION_CONFLICT");
            case "publish", "cancel" -> error(owner, "POST", path(event) + "/" + operation, version(0), 409, "EVENT_VERSION_CONFLICT");
            case "delete" -> error(owner, "DELETE", path(event) + "?expectedVersion=0", null, 409, "EVENT_VERSION_CONFLICT");
            default -> throw new AssertionError("Unknown operation");
        }
        Event saved = events.findById(event.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo("Current");
        assertThat(saved.getVersion()).isEqualTo(1);
        assertThat(saved.getStatus()).isEqualTo(EventStatus.DRAFT);
    }

    @Test
    void eventLookupPrecedesCandidateReferenceLookupAndInvalidPathsAreSanitized() throws Exception {
        error(owner, "PATCH", base + "/" + Long.MAX_VALUE,
                "{\"expectedVersion\":0,\"name\":\"Changed\",\"relatedMemberId\":" + Long.MAX_VALUE + "}",
                404, "RESOURCE_NOT_FOUND");
        for (String id : new String[]{"0", "-1", "invalid", "9223372036854775808"}) {
            error(owner, "GET", base + "/" + id, null, 400, "INVALID_EVENT_REQUEST");
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "invalid", "inactive", "expired"})
    void jwtGatePreventsReadAndWrite(String variant) throws Exception {
        Event event = event(clan, EventStatus.DRAFT, MARKER, START);
        String token = switch (variant) {
            case "missing" -> null;
            case "invalid" -> "Bearer invalid-token";
            case "inactive" -> {
                String issued = bearer(owner);
                owner.setStatus(UserStatus.INACTIVE);
                users.saveAndFlush(owner);
                yield issued;
            }
            case "expired" -> "Bearer " + new JwtTokenProvider(signingSecret, -60_000, 60_000).generateAccessToken(owner.getId());
            default -> throw new AssertionError("Unknown variant");
        };
        assertThat(perform("GET", path(event), null, token, 401).toString()).doesNotContain(MARKER);
        perform("POST", base, "{\"name\":\"Forbidden\"}", token, 401);
        unchanged(event);
    }

    @Test
    void patchOmissionNullAndSameValueEachConsumeVersion() throws Exception {
        Event event = event(clan, EventStatus.DRAFT, "Original", START, member, location);
        send(owner, "PATCH", path(event), "{\"expectedVersion\":0,\"description\":\"Notes\"}", 200);
        JsonNode changed = send(owner, "PATCH", path(event), "{\"expectedVersion\":1,\"name\":\"Changed\"}", 200);
        assertThat(changed.at("/data/description").textValue()).isEqualTo("Notes");
        assertThat(changed.at("/data/relatedMemberId").longValue()).isEqualTo(member.getId());
        JsonNode cleared = send(owner, "PATCH", path(event),
                "{\"expectedVersion\":2,\"description\":null,\"relatedMemberId\":null,\"locationId\":null}", 200);
        assertThat(cleared.at("/data/description").isMissingNode()).isTrue();
        assertThat(cleared.at("/data/relatedMemberId").isMissingNode()).isTrue();
        assertThat(cleared.at("/data/locationId").isMissingNode()).isTrue();
        JsonNode repeated = send(owner, "PATCH", path(event), "{\"expectedVersion\":3,\"name\":\"Changed\"}", 200);
        assertThat(repeated.at("/data/version").longValue()).isEqualTo(4);
        error(owner, "POST", path(event) + "/publish", version(3), 409, "EVENT_VERSION_CONFLICT");
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isEqualTo(4);
    }

    @ParameterizedTest
    @ValueSource(strings = {"create", "patch"})
    void missingAndCrossClanReferencesAreRejectedAtomically(String operation) throws Exception {
        FamilyMember foreignMember = newMember(newTree(otherClan), "Foreign synthetic");
        Location foreignLocation = locations.saveAndFlush(Location.builder().clan(otherClan).name("Foreign synthetic").build());
        Event current = event(clan, EventStatus.DRAFT, "Original", START);
        for (String field : new String[]{"relatedMemberId", "locationId"}) {
            long foreignId = field.equals("relatedMemberId") ? foreignMember.getId() : foreignLocation.getId();
            for (long id : new long[]{foreignId, Long.MAX_VALUE}) {
                ObjectNode body = json.createObjectNode().put("name", "Changed").put(field, id);
                if (operation.equals("patch")) {
                    body.put("expectedVersion", 0);
                }
                error(owner, operation.equals("patch") ? "PATCH" : "POST",
                        operation.equals("patch") ? path(current) : base, body.toString(), 400, "INVALID_EVENT_REFERENCE");
                unchanged(current);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "merged", "pending", "erased"})
    void cannotCreateOrAttachInactiveMember(String state) throws Exception {
        changeMember(m -> {
            switch (state) {
                case "archived" -> m.setArchived(true);
                case "merged" -> m.setMergedInto(newMember(tree, "Canonical synthetic"));
                case "pending" -> m.setErasurePending(true);
                case "erased" -> m.setDirectIdentifiersRemoved(true);
                default -> throw new AssertionError("Unknown state");
            }
        });
        Event current = event(clan, EventStatus.DRAFT, "Original", START);
        error(owner, "POST", base, "{\"name\":\"Changed\",\"relatedMemberId\":" + member.getId() + "}", 400, "INVALID_EVENT_REFERENCE");
        error(owner, "PATCH", path(current), "{\"expectedVersion\":0,\"name\":\"Changed\",\"relatedMemberId\":" + member.getId() + "}", 400, "INVALID_EVENT_REFERENCE");
        unchanged(current);
    }

    @ParameterizedTest
    @ValueSource(strings = {"member", "location"})
    void privateReferencesAllowedInDraftButCannotPublish(String reference) throws Exception {
        Long memberId = null;
        Long locationId = null;
        if (reference.equals("member")) {
            changeMember(m -> m.setVisibility(GenealogyVisibility.RESTRICTED));
            memberId = member.getId();
        } else {
            locationId = privateLocation().getId();
        }
        ObjectNode body = json.createObjectNode().put("name", MARKER).put("startTime", "2026-11-15T09:00:00");
        if (memberId != null) {
            body.put("relatedMemberId", memberId);
        }
        if (locationId != null) {
            body.put("locationId", locationId);
        }
        long id = send(owner, "POST", base, body.toString(), 201).at("/data/id").longValue();
        error(owner, "POST", base + "/" + id + "/publish", version(0), 409, "EVENT_REFERENCE_NOT_SHAREABLE");
        send(owner, "GET", base + "/" + id, null, 200);
        assertThat(events.findById(id).orElseThrow().getStatus()).isEqualTo(EventStatus.DRAFT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"pending", "erased"})
    void privacyHoldHidesEntireEventAndBlocksDetachAndDelete(String state) throws Exception {
        Event event = event(clan, EventStatus.DRAFT, MARKER, START, member, location);
        changeMember(m -> {
            m.setErasurePending(state.equals("pending"));
            m.setDirectIdentifiersRemoved(state.equals("erased"));
        });
        for (User caller : new User[]{owner, reader}) {
            error(caller, "GET", path(event), null, 404, "RESOURCE_NOT_FOUND");
            JsonNode body = send(caller, "GET", base, null, 200);
            assertThat(body.at("/data/totalElements").longValue()).isZero();
            assertThat(body.toString()).doesNotContain(MARKER);
        }
        error(owner, "PATCH", path(event), "{\"expectedVersion\":0,\"relatedMemberId\":null,\"name\":\"Restored\"}", 409, "EVENT_PRIVACY_HOLD");
        error(owner, "POST", path(event) + "/publish", version(0), 409, "EVENT_PRIVACY_HOLD");
        error(owner, "DELETE", path(event) + "?expectedVersion=0", null, 409, "EVENT_PRIVACY_HOLD");
        unchanged(event);
    }

    @ParameterizedTest
    @ValueSource(strings = {"member", "location"})
    void legacyCrossClanReferencesInvisibleEvenToOwner(String reference) throws Exception {
        FamilyMember related = reference.equals("member") ? newMember(newTree(otherClan), "Foreign") : member;
        Location place = reference.equals("location")
                ? locations.saveAndFlush(Location.builder().clan(otherClan).name("Foreign").build()) : location;
        Event event = event(clan, EventStatus.PUBLISHED, MARKER, START, related, place);
        for (User caller : new User[]{owner, reader}) {
            error(caller, "GET", path(event), null, 404, "RESOURCE_NOT_FOUND");
            assertThat(send(caller, "GET", base, null, 200).at("/data/totalElements").longValue()).isZero();
        }
        error(owner, "POST", path(event) + "/cancel", version(0), 404, "RESOURCE_NOT_FOUND");
        unchanged(event);
    }

    @Test
    void publishedPatchCannotClearStartOrIntroducePrivateReference() throws Exception {
        Event event = event(clan, EventStatus.PUBLISHED, "Original", START);
        error(owner, "PATCH", path(event), "{\"expectedVersion\":0,\"name\":\"Changed\",\"startTime\":null}", 400, "INVALID_EVENT_REQUEST");
        error(owner, "PATCH", path(event), "{\"expectedVersion\":0,\"name\":\"Changed\",\"locationId\":" + privateLocation().getId() + "}", 409, "EVENT_REFERENCE_NOT_SHAREABLE");
        unchanged(event);
    }

    @Test
    void publishedReferenceRestrictionHidesTitleIdAndCountFromMembers() throws Exception {
        Event event = event(clan, EventStatus.PUBLISHED, MARKER, START, member, location);
        send(reader, "GET", path(event), null, 200);
        changeMember(m -> m.setVisibility(GenealogyVisibility.RESTRICTED));
        error(reader, "GET", path(event), null, 404, "RESOURCE_NOT_FOUND");
        JsonNode list = send(reader, "GET", base, null, 200);
        assertThat(list.at("/data/totalElements").longValue()).isZero();
        assertThat(list.toString()).doesNotContain(MARKER);
        send(owner, "GET", path(event), null, 200);
        send(owner, "POST", path(event) + "/cancel", version(0), 200);
    }

    @ParameterizedTest
    @ValueSource(strings = {"publishPublished", "publishCancelled", "cancelDraft", "cancelCancelled", "patchCancelled", "deletePublished", "deleteCancelled"})
    void invalidTransitionsAndVersionPriority(String operation) throws Exception {
        EventStatus state = operation.contains("Cancelled") ? EventStatus.CANCELLED
                : operation.contains("Published") ? EventStatus.PUBLISHED : EventStatus.DRAFT;
        Event event = event(clan, state, "Original", START);
        String method = operation.startsWith("patch") ? "PATCH" : operation.startsWith("delete") ? "DELETE" : "POST";
        String suffix = operation.startsWith("publish") ? "/publish" : operation.startsWith("cancel") ? "/cancel" : "";
        for (long version : new long[]{1, 0}) {
            String url = path(event) + suffix + (method.equals("DELETE") ? "?expectedVersion=" + version : "");
            String body = method.equals("DELETE") ? null : method.equals("PATCH")
                    ? "{\"expectedVersion\":" + version + ",\"name\":\"Changed\"}" : version(version);
            error(owner, method, url, body, 409, version == 1 ? "EVENT_VERSION_CONFLICT" : "EVENT_STATE_CONFLICT");
        }
        unchanged(event);
    }

    @Test
    void undatedDraftCannotPublishButPastCivilTimeIsAccepted() throws Exception {
        Event undated = event(clan, EventStatus.DRAFT, "Undated", null);
        error(owner, "POST", path(undated) + "/publish", version(0), 400, "INVALID_EVENT_REQUEST");
        unchanged(undated);
        JsonNode past = send(owner, "POST", base, "{\"name\":\"\\u0110\",\"startTime\":\"1900-01-01T09:00:00\"}", 201);
        long id = past.at("/data/id").longValue();
        assertThat(send(owner, "POST", base + "/" + id + "/publish", version(0), 200)
                .at("/data/startTime").textValue()).isEqualTo("1900-01-01T09:00:00");
    }

    @Test
    void deleteDraftDoesNotDeleteOutboundReferences() throws Exception {
        Event event = event(clan, EventStatus.DRAFT, "Draft", START, member, location);
        send(owner, "DELETE", path(event) + "?expectedVersion=0", null, 204);
        assertThat(events.existsById(event.getId())).isFalse();
        assertThat(members.existsById(member.getId())).isTrue();
        assertThat(locations.existsById(location.getId())).isTrue();
        assertThat(users.existsById(owner.getId())).isTrue();
    }

    @ParameterizedTest
    @ValueSource(strings = {"donation", "disabledRule", "media"})
    void deleteDependencyGuardsPreserveRowsAndVersion(String dependency) throws Exception {
        Event event = event(clan, EventStatus.DRAFT, "Draft", START);
        tx(() -> {
            Event managed = em.find(Event.class, event.getId());
            switch (dependency) {
                case "donation" -> em.persist(Donation.builder().clan(clan).donor(owner).event(managed)
                        .amount(BigDecimal.ONE).status(DonationStatus.FAILED).build());
                case "disabledRule" -> em.persist(NotificationRule.builder().event(managed).enabled(false).build());
                case "media" -> {
                    MediaAsset asset = new MediaAsset();
                    em.persist(asset);
                    managed.getMediaAssets().add(asset);
                }
                default -> throw new AssertionError("Unknown dependency");
            }
            em.flush();
        });
        long version = events.findById(event.getId()).orElseThrow().getVersion();
        error(owner, "DELETE", path(event) + "?expectedVersion=" + version, null, 409, "EVENT_IN_USE");
        assertThat(events.findById(event.getId()).orElseThrow().getVersion()).isEqualTo(version);
        assertThat(events.countDonations(event.getId()) + events.countNotificationRules(event.getId())
                + events.countMedia(event.getId())).isEqualTo(1);
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void invalidBodyDoesNotInsertOrPartiallyPatch(String raw) throws Exception {
        long count = events.count();
        error(owner, "POST", base, raw, 400, "INVALID_EVENT_REQUEST");
        assertThat(events.count()).isEqualTo(count);
        Event event = event(clan, EventStatus.DRAFT, "Original", START);
        ObjectNode patch;
        try {
            JsonNode parsed = json.readTree(raw);
            if (parsed == null || !parsed.isObject()) {
                error(owner, "PATCH", path(event), raw, 400, "INVALID_EVENT_REQUEST");
            } else {
                patch = ((ObjectNode) parsed).deepCopy();
                patch.put("expectedVersion", 0);
                error(owner, "PATCH", path(event), patch.toString(), 400, "INVALID_EVENT_REQUEST");
            }
        } catch (JsonProcessingException ex) {
            error(owner, "PATCH", path(event), raw, 400, "INVALID_EVENT_REQUEST");
        }
        unchanged(event);
    }

    static Stream<String> invalidBodies() {
        return Stream.of("{}", "[]", "null", "{", "{\"name\":null}", "{\"name\":\" \"}",
                "{\"name\":123}", "{\"name\":\"x\\u0000\"}", "{\"name\":\"" + "x".repeat(256) + "\"}",
                "{\"name\":\"Changed\",\"description\":\"" + "x".repeat(5001) + "\"}",
                "{\"name\":\"Changed\",\"type\":null}", "{\"name\":\"Changed\",\"type\":\"other\"}",
                "{\"name\":\"Changed\",\"locationId\":\"1\"}", "{\"name\":\"Changed\",\"relatedMemberId\":1.5}",
                "{\"name\":\"Changed\",\"locationId\":0}", "{\"name\":\"Changed\",\"organizerId\":1}",
                "{\"name\":\"Changed\",\"status\":\"PUBLISHED\"}", "{\"name\":\"Changed\",\"clanId\":1}",
                "{\"name\":\"Changed\",\"mediaAssetIds\":[1]}", "{\"name\":\"Changed\",\"timeZone\":\"UTC\"}",
                "{\"name\":\"Changed\",\"startTime\":\"2026-11-15T09:00:00Z\"}",
                "{\"name\":\"Changed\",\"startTime\":\"2026-11-15T09:00:00+07:00\"}",
                "{\"name\":\"Changed\",\"startTime\":\"2026-11-15T09:00:00.5\"}",
                "{\"name\":\"Changed\",\"startTime\":\"2026-02-30T09:00:00\"}",
                "{\"name\":\"Changed\",\"startTime\":\"2026-11-15T09:00:00\",\"endTime\":\"2026-11-15T09:00:00\"}");
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "-1", "1.5", "true", "\"0\"", "9223372036854775808"})
    void invalidVersionNeverMutates(String value) throws Exception {
        Event event = event(clan, EventStatus.DRAFT, "Original", START);
        error(owner, "PATCH", path(event), "{\"expectedVersion\":" + value + ",\"name\":\"Changed\"}", 400, "INVALID_EVENT_REQUEST");
        error(owner, "POST", path(event) + "/publish", "{\"expectedVersion\":" + value + "}", 400, "INVALID_EVENT_REQUEST");
        unchanged(event);
    }

    @ParameterizedTest
    @ValueSource(strings = {"page=-1", "page=foo", "size=0", "size=101", "page=2147483647&size=100",
            "type=other", "status=UNKNOWN", "status=", "q=PRIVATE", "sort=id,desc", "page=0&page=1",
            "from=2026-11-15T09:00:00", "from=2026-11-15T09:00:00&to=2026-11-15T09:00:00"})
    void invalidQueryIsSanitized(String query) throws Exception {
        error(owner, "GET", base + "?" + query, null, 400, "INVALID_EVENT_REQUEST");
    }

    @Test
    void patchMergedCandidateValidationIsAtomic() throws Exception {
        Event event = event(clan, EventStatus.DRAFT, "Original", START);
        error(owner, "PATCH", path(event), "{\"expectedVersion\":0,\"name\":\"Changed\",\"endTime\":\"2026-11-15T08:00:00\"}", 400, "INVALID_EVENT_REQUEST");
        error(owner, "PATCH", path(event), version(0), 400, "INVALID_EVENT_REQUEST");
        error(owner, "PATCH", path(event), "{\"name\":\"Changed\"}", 400, "INVALID_EVENT_REQUEST");
        error(owner, "POST", path(event) + "/publish", "{\"expectedVersion\":0,\"status\":\"PUBLISHED\"}", 400, "INVALID_EVENT_REQUEST");
        unchanged(event);
    }

    @Test
    void deleteRequiresOnlyVersionQueryAndNoBody() throws Exception {
        Event event = event(clan, EventStatus.DRAFT, "Original", START);
        for (String query : new String[]{"", "?expectedVersion=-1", "?expectedVersion=1.5", "?expectedVersion=0&expectedVersion=0", "?expectedVersion=0&force=true"}) {
            error(owner, "DELETE", path(event) + query, null, 400, "INVALID_EVENT_REQUEST");
        }
        error(owner, "DELETE", path(event) + "?expectedVersion=0", "{}", 400, "INVALID_EVENT_REQUEST");
        unchanged(event);
    }

    @Test
    void unsupportedMediaTypeIs415WithoutServerErrorOrEcho() throws Exception {
        long count = events.count();
        MvcResult result = mvc.perform(request(HttpMethod.POST, base).header(HttpHeaders.AUTHORIZATION, bearer(owner))
                .contentType(MediaType.TEXT_PLAIN).content(MARKER)).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(415);
        JsonNode body = json.readTree(result.getResponse().getContentAsString());
        assertThat(body.get("status").intValue()).isEqualTo(415);
        assertThat(body.toString()).doesNotContain(MARKER);
        assertThat(events.count()).isEqualTo(count);
    }

    @ParameterizedTest
    @ValueSource(strings = {"donation", "rule", "media"})
    void databaseRejectsNativeDeleteWithoutCascadingDependencies(String dependency) {
        Event event = event(clan, EventStatus.DRAFT, "Synthetic dependency", START);
        tx(() -> {
            Event managed = em.find(Event.class, event.getId());
            switch (dependency) {
                case "donation" -> em.persist(Donation.builder().clan(clan).donor(owner).event(managed)
                        .amount(BigDecimal.ONE).status(DonationStatus.FAILED).build());
                case "rule" -> em.persist(NotificationRule.builder().event(managed).enabled(false).build());
                case "media" -> {
                    MediaAsset asset = new MediaAsset();
                    em.persist(asset);
                    managed.getMediaAssets().add(asset);
                }
                default -> throw new AssertionError("Unknown dependency");
            }
            em.flush();
        });
        long version = events.findById(event.getId()).orElseThrow().getVersion();
        Throwable error = catchThrowable(() -> tx(() -> events.deleteDraftRow(event.getId(), clan.getId(), version)));
        assertThat(error).isInstanceOf(DataIntegrityViolationException.class);
        ConstraintViolationException constraint = (ConstraintViolationException) error.getCause();
        assertThat(EventConstraintViolation.deleteDependency(error))
                .as("vendor=%s SQLState=%s constraint=%s", constraint.getSQLException().getClass().getSimpleName(),
                        constraint.getSQLState(), constraint.getConstraintName().split(":", 2)[0])
                .isTrue();
        assertThat(events.existsById(event.getId())).isTrue();
        assertThat(events.countDonations(event.getId()) + events.countNotificationRules(event.getId())
                + events.countMedia(event.getId())).isEqualTo(1);
    }

    private Event event(Clan clan, EventStatus state, String name, LocalDateTime start) {
        return event(clan, state, name, start, null, null);
    }

    private Event event(Clan clan, EventStatus state, String name, LocalDateTime start, FamilyMember member, Location location) {
        return events.saveAndFlush(Event.builder().clan(clan).organizer(owner).name(name).description("Synthetic notes")
                .status(state).type(EventType.OTHER).startTime(start).relatedMember(member).location(location).build());
    }

    private Location privateLocation() {
        return locations.saveAndFlush(Location.builder().clan(clan).name("Private synthetic").visibility(LocationVisibility.PRIVATE).build());
    }

    private void changeMember(Consumer<FamilyMember> change) {
        tx(() -> {
            change.accept(em.find(FamilyMember.class, member.getId()));
            em.flush();
        });
    }

    private void tx(Runnable work) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> work.run());
    }

    private String path(Event event) {
        return base + "/" + event.getId();
    }

    private String version(long version) {
        return "{\"expectedVersion\":" + version + "}";
    }

    private void unchanged(Event original) {
        Event saved = events.findById(original.getId()).orElseThrow();
        assertThat(saved.getName()).isEqualTo(original.getName());
        assertThat(saved.getDescription()).isEqualTo(original.getDescription());
        assertThat(saved.getStartTime()).isEqualTo(original.getStartTime());
        assertThat(saved.getEndTime()).isEqualTo(original.getEndTime());
        assertThat(saved.getStatus()).isEqualTo(original.getStatus());
        assertThat(saved.getVersion()).isEqualTo(original.getVersion());
    }

    private JsonNode send(User caller, String method, String url, String body, int expected) throws Exception {
        return perform(method, url, body, bearer(caller), expected);
    }

    private JsonNode error(User caller, String method, String url, String body, int expected, String code) throws Exception {
        JsonNode response = send(caller, method, url, body, expected);
        assertThat(response.get("errorCode").textValue()).isEqualTo(code);
        assertThat(response.toString()).doesNotContain(MARKER, "Foreign synthetic", "passwordHash", "email", "phone", "Changed");
        assertThat(response.has("data")).isFalse();
        return response;
    }

    private JsonNode perform(String method, String url, String body, String token, int expected) throws Exception {
        MockHttpServletRequestBuilder builder = request(HttpMethod.valueOf(method), url);
        if (token != null) {
            builder.header(HttpHeaders.AUTHORIZATION, token);
        }
        if (body != null) {
            builder.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        MvcResult result = mvc.perform(builder).andReturn();
        assertThat(result.getResponse().getStatus()).isEqualTo(expected);
        if (expected == 204) {
            assertThat(result.getResponse().getContentAsString()).isEmpty();
            assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).contains("no-store");
            return json.nullNode();
        }
        JsonNode response = json.readTree(result.getResponse().getContentAsString());
        assertThat(response.get("status").intValue()).isEqualTo(expected);
        if (expected != 401) {
            assertThat(result.getResponse().getHeader(HttpHeaders.CACHE_CONTROL)).isEqualTo("no-store");
        }
        return response;
    }
}
