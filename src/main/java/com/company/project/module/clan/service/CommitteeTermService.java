package com.company.project.module.clan.service;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.ValidationException;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.dto.request.CommitteeAppointmentRequest;
import com.company.project.module.clan.dto.request.CreateCommitteeTermRequest;
import com.company.project.module.clan.dto.response.CommitteeTermResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanCommitteeMembership;
import com.company.project.module.clan.entity.ClanCommitteeTerm;
import com.company.project.module.clan.enums.ClanTermStatus;
import com.company.project.module.clan.enums.CommitteePosition;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanCommitteeMembershipRepository;
import com.company.project.module.clan.repository.ClanCommitteeTermRepository;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.familytree.repository.FamilyMemberRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class CommitteeTermService {
    private final ClanRepository clans;
    private final ClanMembershipRepository clanMembers;
    private final ClanCommitteeTermRepository terms;
    private final ClanCommitteeMembershipRepository appointments;
    private final FamilyMemberRepository familyMembers;
    private final MemberAccountLinkRepository accountLinks;
    private final UserRepository users;
    private final ClanAuthorization authorization;
    private final AuditLogService audit;

    @Transactional(readOnly = true)
    public List<CommitteeTermResponse> list(Long clanId) {
        Clan clan = clan(clanId);
        Long caller = authorization.caller().getId();
        if (!caller.equals(clan.getOwner() == null ? null : clan.getOwner().getId())
                && !clanMembers.existsByUserIdAndClanIdAndStatus(caller, clanId, MembershipStatus.ACTIVE)) {
            throw new AccessDeniedException("Clan membership required");
        }
        boolean owner = clan.getOwner() != null && caller.equals(clan.getOwner().getId());
        return terms.findByClanIdOrderByTermStartDateDesc(clanId).stream()
                .filter(term -> owner || term.getStatus() != ClanTermStatus.DRAFT)
                .map(term -> response(term, owner)).toList();
    }

    @Transactional
    public CommitteeTermResponse create(Long clanId, CreateCommitteeTermRequest request) {
        Clan clan = lockedOwner(clanId);
        if (request.termEndDate().isBefore(request.termStartDate())) {
            throw new ValidationException("Term end must follow start");
        }
        if (request.historical() && request.termEndDate().isAfter(LocalDate.now())) {
            throw new ValidationException("Historical term cannot end in the future");
        }
        ClanCommitteeTerm term = terms.saveAndFlush(ClanCommitteeTerm.builder()
                .clan(clan).termName(request.termName().trim())
                .termStartDate(request.termStartDate()).termEndDate(request.termEndDate())
                .description(request.description() == null ? null : request.description().trim())
                .status(request.historical() ? ClanTermStatus.PAST : ClanTermStatus.DRAFT).build());
        audit("COMMITTEE_TERM_CREATE", "COMMITTEE_TERM", term.getId(),
                Map.of("clanId", clanId, "status", term.getStatus().name()));
        return response(term);
    }

    @Transactional
    public CommitteeTermResponse activate(Long clanId, Long termId) {
        lockedOwner(clanId);
        ClanCommitteeTerm term = term(clanId, termId);
        if (term.getStatus() != ClanTermStatus.DRAFT) conflict("Only a draft term can be activated");
        if (terms.existsByClanIdAndStatus(clanId, ClanTermStatus.CURRENT)) {
            conflict("Close the current term before activating another");
        }
        LocalDate today = LocalDate.now();
        if (today.isBefore(term.getTermStartDate()) || today.isAfter(term.getTermEndDate())) {
            throw new ValidationException("Current date must be within the term period");
        }
        long heads = appointments.findByTermId(termId).stream()
                .filter(a -> a.getPosition() == CommitteePosition.CLAN_HEAD)
                .filter(a -> activeOn(a, today)).count();
        if (heads != 1) conflict("Exactly one active clan head is required");
        term.setStatus(ClanTermStatus.CURRENT);
        audit("COMMITTEE_TERM_ACTIVATE", "COMMITTEE_TERM", termId, Map.of("clanId", clanId));
        return response(terms.saveAndFlush(term));
    }

    @Transactional
    public CommitteeTermResponse close(Long clanId, Long termId, LocalDate endDate) {
        lockedOwner(clanId);
        ClanCommitteeTerm term = term(clanId, termId);
        if (term.getStatus() != ClanTermStatus.CURRENT) conflict("Only a current term can be closed");
        if (endDate.isBefore(term.getTermStartDate()) || endDate.isAfter(LocalDate.now())) {
            throw new ValidationException("Closing date is outside the valid period");
        }
        if (appointments.findByTermId(termId).stream().anyMatch(a -> a.getStartDate().isAfter(endDate))) {
            throw new ValidationException("Appointments starting after the closing date must be corrected first");
        }
        term.setTermEndDate(endDate);
        term.setStatus(ClanTermStatus.PAST);
        for (ClanCommitteeMembership a : appointments.findByTermId(termId)) {
            if (a.getEndDate() == null || a.getEndDate().isAfter(endDate)) {
                a.setEndDate(endDate);
            }
        }
        audit("COMMITTEE_TERM_CLOSE", "COMMITTEE_TERM", termId,
                Map.of("clanId", clanId, "endEpochDay", endDate.toEpochDay()));
        return response(terms.saveAndFlush(term));
    }

    @Transactional
    public CommitteeTermResponse appoint(Long clanId, Long termId, CommitteeAppointmentRequest request) {
        lockedOwner(clanId);
        ClanCommitteeTerm term = term(clanId, termId);
        if (term.getStatus() == ClanTermStatus.PAST && request.endDate() == null) {
            throw new ValidationException("Historical appointment requires an end date");
        }
        if (request.position() == CommitteePosition.OTHER
                && (request.customPositionTitle() == null || request.customPositionTitle().isBlank())) {
            throw new ValidationException("Custom title is required for OTHER position");
        }
        LocalDate start = request.startDate();
        LocalDate end = request.endDate() == null ? term.getTermEndDate() : request.endDate();
        if (start.isBefore(term.getTermStartDate()) || end.isAfter(term.getTermEndDate()) || end.isBefore(start)) {
            throw new ValidationException("Appointment period must be within the term");
        }
        FamilyMember person = familyMembers.findByIdAndFamilyTreeClanId(request.familyMemberId(), clanId)
                .orElseThrow(() -> new ResourceNotFoundException("FamilyMember", request.familyMemberId()));
        if (person.isArchived() || person.isErasurePending() || person.isDirectIdentifiersRemoved()) {
            throw new ValidationException("Family member is unavailable");
        }
        if (term.getStatus() != ClanTermStatus.PAST && person.getLifeStatus() == LifeStatus.DECEASED) {
            throw new ValidationException("Deceased member cannot be appointed to a future/current term");
        }
        User user = null;
        if (request.userId() != null) {
            user = users.findById(request.userId())
                    .filter(u -> u.getStatus() == UserStatus.ACTIVE)
                    .orElseThrow(() -> new ResourceNotFoundException("Active user", request.userId()));
            if (!clanMembers.existsByUserIdAndClanIdAndStatus(user.getId(), clanId, MembershipStatus.ACTIVE)) {
                throw new ValidationException("User must be an active clan member");
            }
            if (!accountLinks.existsByMemberIdAndTargetUserIdAndStatus(
                    person.getId(), user.getId(), AccountLinkStatus.CONFIRMED)) {
                throw new ValidationException("User must have a confirmed link to this family member");
            }
        }
        for (ClanCommitteeMembership existing : appointments.findByTermId(termId)) {
            LocalDate existingEnd = existing.getEndDate() == null ? term.getTermEndDate() : existing.getEndDate();
            boolean overlaps = !end.isBefore(existing.getStartDate()) && !start.isAfter(existingEnd);
            if (overlaps && (existing.getFamilyMember().getId().equals(person.getId())
                    || request.position() == CommitteePosition.CLAN_HEAD
                    && existing.getPosition() == CommitteePosition.CLAN_HEAD)) {
                conflict("Appointment overlaps another assignment");
            }
        }
        ClanCommitteeMembership saved = appointments.saveAndFlush(ClanCommitteeMembership.builder()
                .term(term).familyMember(person).user(user).position(request.position())
                .customPositionTitle(request.position() == CommitteePosition.OTHER
                        ? request.customPositionTitle().trim() : null)
                .startDate(start).endDate(request.endDate()).build());
        audit("COMMITTEE_APPOINT", "COMMITTEE_APPOINTMENT", saved.getId(),
                Map.of("clanId", clanId, "termId", termId, "familyMemberId", person.getId(),
                        "position", request.position().name()));
        return response(term);
    }

    @Transactional
    public CommitteeTermResponse endAppointment(Long clanId, Long termId, Long appointmentId, LocalDate endDate) {
        lockedOwner(clanId);
        ClanCommitteeTerm term = term(clanId, termId);
        if (term.getStatus() == ClanTermStatus.PAST) conflict("Historical appointment is immutable");
        ClanCommitteeMembership a = appointments.findById(appointmentId)
                .filter(row -> row.getTerm().getId().equals(termId))
                .orElseThrow(() -> new ResourceNotFoundException("Committee appointment", appointmentId));
        if (endDate.isBefore(a.getStartDate()) || endDate.isAfter(term.getTermEndDate())
                || term.getStatus() == ClanTermStatus.CURRENT && endDate.isAfter(LocalDate.now())) {
            throw new ValidationException("Invalid appointment end date");
        }
        if (a.getEndDate() != null && !endDate.isBefore(a.getEndDate())) {
            conflict("Appointment was already ended");
        }
        a.setEndDate(endDate);
        audit("COMMITTEE_APPOINTMENT_END", "COMMITTEE_APPOINTMENT", appointmentId,
                Map.of("clanId", clanId, "termId", termId, "endEpochDay", endDate.toEpochDay()));
        return response(term);
    }

    @Transactional
    public CommitteeTermResponse removeDraftAppointment(Long clanId, Long termId, Long appointmentId) {
        lockedOwner(clanId);
        ClanCommitteeTerm term = term(clanId, termId);
        if (term.getStatus() != ClanTermStatus.DRAFT) {
            conflict("Only draft appointments can be removed");
        }
        ClanCommitteeMembership appointment = appointments.findById(appointmentId)
                .filter(row -> row.getTerm().getId().equals(termId))
                .orElseThrow(() -> new ResourceNotFoundException("Committee appointment", appointmentId));
        appointments.delete(appointment);
        appointments.flush();
        audit("COMMITTEE_APPOINTMENT_REMOVE_DRAFT", "COMMITTEE_APPOINTMENT", appointmentId,
                Map.of("clanId", clanId, "termId", termId, "familyMemberId",
                        appointment.getFamilyMember().getId()));
        return response(term);
    }

    private Clan lockedOwner(Long clanId) {
        clans.lockId(clanId).orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
        Clan clan = clan(clanId);
        authorization.requireOwner(clan);
        return clan;
    }

    private Clan clan(Long clanId) {
        return clans.findById(clanId).orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
    }

    private ClanCommitteeTerm term(Long clanId, Long termId) {
        return terms.findById(termId).filter(t -> t.getClan().getId().equals(clanId))
                .orElseThrow(() -> new ResourceNotFoundException("Committee term", termId));
    }

    private CommitteeTermResponse response(ClanCommitteeTerm term) {
        return response(term, true);
    }

    private CommitteeTermResponse response(ClanCommitteeTerm term, boolean owner) {
        return new CommitteeTermResponse(term.getId(), term.getClan().getId(), term.getTermName(),
                term.getTermStartDate(), term.getTermEndDate(), term.getStatus(), term.getDescription(),
                appointments.findByTermId(term.getId()).stream()
                        .filter(a -> owner || !a.getFamilyMember().isArchived()
                                && !a.getFamilyMember().isErasurePending()
                                && !a.getFamilyMember().isDirectIdentifiersRemoved()
                                && a.getFamilyMember().getVisibility() != GenealogyVisibility.RESTRICTED)
                        .map(a -> new CommitteeTermResponse.Appointment(
                        a.getId(), a.getFamilyMember().getId(), a.getFamilyMember().getFullName(),
                        a.getUser() == null ? null : a.getUser().getId(), a.getPosition(),
                        a.getCustomPositionTitle(), a.getStartDate(), a.getEndDate())).toList());
    }

    private boolean activeOn(ClanCommitteeMembership a, LocalDate date) {
        return !a.getStartDate().isAfter(date) && (a.getEndDate() == null || !a.getEndDate().isBefore(date));
    }

    private void audit(String action, String entityType, Long entityId, Map<String, ?> metadata) {
        audit.append(new AuditEntry(authorization.callerId(), action, entityType, entityId, metadata));
    }

    private static void conflict(String message) {
        throw new BusinessException("COMMITTEE_TERM_CONFLICT", message, HttpStatus.CONFLICT);
    }
}
