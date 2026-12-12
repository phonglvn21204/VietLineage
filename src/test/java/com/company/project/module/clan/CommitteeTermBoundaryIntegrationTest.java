package com.company.project.module.clan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanCommitteeMembership;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanCommitteeMembershipRepository;
import com.company.project.module.clan.repository.ClanCommitteeTermRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.fasterxml.jackson.databind.JsonNode;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

@SpringBootTest
@AutoConfigureMockMvc
class CommitteeTermBoundaryIntegrationTest extends GenealogyTestFixture {
    @Autowired private ClanCommitteeTermRepository terms;
    @Autowired private ClanCommitteeMembershipRepository appointments;
    @Autowired private MemberAccountLinkRepository accountLinks;

    private User owner;
    private User reader;
    private Clan clan;
    private FamilyTree tree;
    private FamilyMember person;
    private LocalDate today;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        person = newMember(tree, "Private committee profile");
        today = LocalDate.now();
    }

    @ParameterizedTest
    @ValueSource(strings = {"SAME_PERSON_DIFFERENT_POSITION", "DIFFERENT_PERSON_SAME_HEAD_POSITION"})
    void appointmentPeriodsIncludeBothEndpointsWithoutAllowingOverlappingPeopleOrHeads(String conflict)
            throws Exception {
        LocalDate start = today.minusDays(10);
        LocalDate end = today.plusDays(10);
        long termId = createTerm(start, end, false);
        appoint(termId, appointment(person, "CLAN_HEAD", start, today), 201);
        FamilyMember next = conflict.equals("SAME_PERSON_DIFFERENT_POSITION")
                ? person : newMember(tree, "Next committee head");
        String position = conflict.equals("SAME_PERSON_DIFFERENT_POSITION") ? "TREASURER" : "CLAN_HEAD";

        JsonNode rejected = appoint(termId, appointment(next, position, today, end), 409);

        assertThat(rejected.path("errorCode").asText()).isEqualTo("COMMITTEE_TERM_CONFLICT");
        assertThat(appointments.findByTermId(termId)).hasSize(1);
        assertThat(appointments.findByTermId(termId).get(0).getEndDate()).isEqualTo(today);

        appoint(termId, appointment(next, position, today.plusDays(1), end), 201);

        assertThat(appointments.findByTermId(termId))
                .extracting(row -> row.getFamilyMember().getId(), row -> row.getPosition().name(),
                        ClanCommitteeMembership::getStartDate, ClanCommitteeMembership::getEndDate)
                .containsExactlyInAnyOrder(
                        tuple(person.getId(), "CLAN_HEAD", start, today),
                        tuple(next.getId(), position, today.plusDays(1), end));
        assertThat(terms.findById(termId).orElseThrow().getStatus()).isEqualTo(ClanTermStatus.DRAFT);
    }

    @ParameterizedTest
    @ValueSource(strings = {"INACTIVE_ACCOUNT", "INACTIVE_CLAN_MEMBERSHIP"})
    void confirmedIdentityLinkDoesNotOverrideRevokedAccountOrClanEligibility(String revoked)
            throws Exception {
        long termId = createTerm(today.minusDays(10), today.plusDays(10), false);
        User candidate = newUser();
        ClanMembership membership = memberships.saveAndFlush(ClanMembership.builder()
                .user(candidate).clan(clan).status(MembershipStatus.ACTIVE).build());
        MemberAccountLink link = accountLinks.saveAndFlush(MemberAccountLink.builder()
                .familyTree(tree).member(person).targetUser(candidate).proposedBy(owner)
                .confirmedUser(candidate).confirmedMember(person).confirmedAt(today.atStartOfDay())
                .status(AccountLinkStatus.CONFIRMED).build());
        if (revoked.equals("INACTIVE_ACCOUNT")) {
            candidate.setStatus(UserStatus.INACTIVE);
            users.saveAndFlush(candidate);
        } else {
            membership.setStatus(MembershipStatus.INACTIVE);
            memberships.saveAndFlush(membership);
        }
        Map<String, Object> request = appointment(person, "TREASURER", today, null);
        request.put("userId", candidate.getId());

        JsonNode rejected = appoint(termId, request, revoked.equals("INACTIVE_ACCOUNT") ? 404 : 400);

        assertThat(rejected.path("message").asText()).contains(
                revoked.equals("INACTIVE_ACCOUNT") ? "Active user" : "active clan member");
        assertThat(appointments.findByTermId(termId)).isEmpty();
        assertThat(accountLinks.findById(link.getId()).orElseThrow().getStatus())
                .isEqualTo(AccountLinkStatus.CONFIRMED);

        candidate.setStatus(UserStatus.ACTIVE);
        users.saveAndFlush(candidate);
        membership.setStatus(MembershipStatus.ACTIVE);
        memberships.saveAndFlush(membership);
        JsonNode accepted = appoint(termId, request, 201).path("data");

        assertThat(accepted.path("appointments").size()).isEqualTo(1);
        assertThat(accepted.at("/appointments/0/familyMemberId").longValue()).isEqualTo(person.getId());
        assertThat(accepted.at("/appointments/0/userId").longValue()).isEqualTo(candidate.getId());
        assertThat(clans.findById(clan.getId()).orElseThrow().getOwner().getId()).isEqualTo(owner.getId());
    }

    @Test
    void endingAppointmentRequiresOwnerAndMatchingTermScope() throws Exception {
        long termId = createTerm(today.minusDays(10), today.plusDays(10), false);
        long otherTerm = createTerm(today.minusDays(20), today.plusDays(20), false);
        long appointmentId = appoint(termId,
                appointment(person, "CLAN_HEAD", today.minusDays(10), null), 201)
                .at("/data/appointments/0/id").longValue();

        endAppointment(reader, termId, appointmentId, today, 403);
        endAppointment(owner, otherTerm, appointmentId, today, 404);

        assertThat(appointments.findById(appointmentId).orElseThrow().getEndDate()).isNull();
        assertThat(appointments.findByTermId(otherTerm)).isEmpty();
        endAppointment(owner, termId, appointmentId, today, 200);
        assertThat(appointments.findById(appointmentId).orElseThrow().getEndDate()).isEqualTo(today);
        assertThat(appointments.findByTermId(termId)).hasSize(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {"BEFORE_APPOINTMENT_START", "AFTER_TERM_END", "FUTURE_WITHIN_TERM"})
    void currentAppointmentCannotEndOutsideItsPeriodOrInTheFuture(String boundary) throws Exception {
        LocalDate start = today.minusDays(10);
        LocalDate termEnd = today.plusDays(10);
        long termId = createTerm(start, termEnd, false);
        long appointmentId = appoint(termId, appointment(person, "CLAN_HEAD", start, null), 201)
                .at("/data/appointments/0/id").longValue();
        activate(termId);
        LocalDate requested = switch (boundary) {
            case "BEFORE_APPOINTMENT_START" -> start.minusDays(1);
            case "AFTER_TERM_END" -> termEnd.plusDays(1);
            case "FUTURE_WITHIN_TERM" -> today.plusDays(2);
            default -> throw new IllegalArgumentException(boundary);
        };

        JsonNode rejected = endAppointment(owner, termId, appointmentId, requested, 400);

        assertThat(rejected.path("message").asText()).contains("Invalid appointment end date");
        assertThat(appointments.findById(appointmentId).orElseThrow().getEndDate()).isNull();
        assertThat(terms.findById(termId).orElseThrow().getStatus()).isEqualTo(ClanTermStatus.CURRENT);
        assertThat(appointments.findByTermId(termId)).hasSize(1);
    }

    @Test
    void endedAppointmentCanBeShortenedButCannotBeExtendedOrEndedAgain() throws Exception {
        LocalDate start = today.minusDays(10);
        long termId = createTerm(start, today.plusDays(10), false);
        long appointmentId = appoint(termId, appointment(person, "CLAN_HEAD", start, null), 201)
                .at("/data/appointments/0/id").longValue();
        LocalDate firstEnd = today.plusDays(5);
        endAppointment(owner, termId, appointmentId, firstEnd, 200);

        JsonNode repeated = endAppointment(owner, termId, appointmentId, firstEnd, 409);
        JsonNode extended = endAppointment(owner, termId, appointmentId, firstEnd.plusDays(1), 409);

        assertThat(repeated.path("errorCode").asText()).isEqualTo("COMMITTEE_TERM_CONFLICT");
        assertThat(extended.path("errorCode").asText()).isEqualTo("COMMITTEE_TERM_CONFLICT");
        assertThat(appointments.findById(appointmentId).orElseThrow().getEndDate()).isEqualTo(firstEnd);
        LocalDate shorterEnd = firstEnd.minusDays(1);
        endAppointment(owner, termId, appointmentId, shorterEnd, 200);

        ClanCommitteeMembership saved = appointments.findById(appointmentId).orElseThrow();
        assertThat(saved.getStartDate()).isEqualTo(start);
        assertThat(saved.getEndDate()).isEqualTo(shorterEnd);
        assertThat(appointments.findByTermId(termId)).hasSize(1);
        assertThat(terms.findById(termId).orElseThrow().getStatus()).isEqualTo(ClanTermStatus.DRAFT);
    }

    @Test
    void historicalAppointmentsRequireClosedDatesAndRejectLaterEdits() throws Exception {
        LocalDate start = today.minusYears(10);
        LocalDate end = today.minusYears(1);
        long termId = createTerm(start, end, true);
        person.setLifeStatus(LifeStatus.DECEASED);
        person.setDateOfDeath(end.plusDays(1));
        members.saveAndFlush(person);

        JsonNode missingEnd = appoint(termId, appointment(person, "CLAN_HEAD", start, null), 400);

        assertThat(missingEnd.path("message").asText()).contains("Historical appointment requires an end date");
        assertThat(appointments.findByTermId(termId)).isEmpty();
        long appointmentId = appoint(termId, appointment(person, "CLAN_HEAD", start, end), 201)
                .at("/data/appointments/0/id").longValue();
        JsonNode immutable = endAppointment(owner, termId, appointmentId, end.minusDays(1), 409);

        assertThat(immutable.path("message").asText()).contains("Historical appointment is immutable");
        assertThat(appointments.findById(appointmentId).orElseThrow().getEndDate()).isEqualTo(end);
        assertThat(terms.findById(termId).orElseThrow().getStatus()).isEqualTo(ClanTermStatus.PAST);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ARCHIVED", "ERASURE_PENDING", "IDENTIFIERS_REMOVED"})
    void memberReadHidesAppointmentsWhoseProfileBecameUnavailable(String unavailable) throws Exception {
        long termId = createTerm(today.minusDays(10), today.plusDays(10), false);
        long appointmentId = appoint(termId,
                appointment(person, "CLAN_HEAD", today.minusDays(10), null), 201)
                .at("/data/appointments/0/id").longValue();
        activate(termId);
        assertThat(list(reader).at("/0/appointments/0/familyMemberId").longValue()).isEqualTo(person.getId());
        switch (unavailable) {
            case "ARCHIVED" -> person.setArchived(true);
            case "ERASURE_PENDING" -> person.setErasurePending(true);
            case "IDENTIFIERS_REMOVED" -> person.setDirectIdentifiersRemoved(true);
            default -> throw new IllegalArgumentException(unavailable);
        }
        members.saveAndFlush(person);

        JsonNode visibleToOwner = list(owner);
        JsonNode visibleToMember = list(reader);

        assertThat(visibleToOwner.at("/0/appointments/0/id").longValue()).isEqualTo(appointmentId);
        assertThat(visibleToMember.at("/0/id").longValue()).isEqualTo(termId);
        assertThat(visibleToMember.at("/0/appointments").size()).isZero();
        assertThat(visibleToMember.toString()).doesNotContain("Private committee profile");
        assertThat(appointments.findById(appointmentId)).isPresent();
    }

    private long createTerm(LocalDate start, LocalDate end, boolean historical) throws Exception {
        var response = mvc.perform(post(base()).header("Authorization", bearer(owner))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of(
                                "termName", "Boundary review term", "termStartDate", start.toString(),
                                "termEndDate", end.toString(), "historical", historical))))
                .andExpect(status().isCreated()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).at("/data/id").longValue();
    }

    private Map<String, Object> appointment(FamilyMember member, String position,
            LocalDate start, LocalDate end) {
        Map<String, Object> request = new LinkedHashMap<>();
        request.put("familyMemberId", member.getId());
        request.put("position", position);
        request.put("startDate", start.toString());
        if (end != null) {
            request.put("endDate", end.toString());
        }
        return request;
    }

    private JsonNode appoint(long termId, Map<String, Object> request, int expectedStatus)
            throws Exception {
        var response = mvc.perform(post(base() + "/" + termId + "/appointments")
                        .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(request)))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse();
        return json.readTree(response.getContentAsString());
    }

    private void activate(long termId) throws Exception {
        mvc.perform(post(base() + "/" + termId + "/activate").header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
    }

    private JsonNode endAppointment(User caller, long termId, long appointmentId,
            LocalDate end, int expectedStatus) throws Exception {
        var response = mvc.perform(post(base() + "/" + termId + "/appointments/" + appointmentId + "/end")
                        .header("Authorization", bearer(caller)).param("endDate", end.toString()))
                .andExpect(status().is(expectedStatus)).andReturn().getResponse();
        return json.readTree(response.getContentAsString());
    }

    private JsonNode list(User caller) throws Exception {
        var response = mvc.perform(get(base()).header("Authorization", bearer(caller)))
                .andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).path("data");
    }

    private String base() {
        return "/api/v1/clans/" + clan.getId() + "/committee-terms";
    }
}
