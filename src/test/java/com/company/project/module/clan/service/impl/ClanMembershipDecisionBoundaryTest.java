package com.company.project.module.clan.service.impl;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.DuplicateResourceException;
import com.company.project.module.clan.dto.request.AddClanMemberRequest;
import com.company.project.module.clan.dto.request.CreateClanRoleRequest;
import com.company.project.module.clan.dto.request.UpdateClanRequest;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.mapper.ClanMapper;
import com.company.project.module.clan.repository.ClanHeritageProfileRepository;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.clan.support.ClanOwnershipWriter;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.repository.UserRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import jakarta.validation.Validator;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapstruct.factory.Mappers;
import org.mockito.InOrder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ClanMembershipDecisionBoundaryTest {
    private final ClanRepository clans = mock(ClanRepository.class);
    private final ClanMembershipRepository memberships = mock(ClanMembershipRepository.class);
    private final ClanRoleRepository roles = mock(ClanRoleRepository.class);
    private final UserRepository users = mock(UserRepository.class);
    private final ClanAuthorization auth = mock(ClanAuthorization.class);
    private final EntityManager em = mock(EntityManager.class);
    private final ClanServiceImpl service = new ClanServiceImpl(clans, mock(ClanOwnershipWriter.class),
            mock(ClanHeritageProfileRepository.class), memberships, roles, users, Mappers.getMapper(ClanMapper.class),
            auth, mock(Validator.class), em);
    private final User owner = User.builder().id(1L).build();
    private final User target = User.builder().id(2L).fullName("Synthetic member").build();
    private final Clan clan = Clan.builder().id(10L).owner(owner).name("Original clan")
            .description("Original description").avatarUrl("https://example.test/avatar.png")
            .coverUrl("https://example.test/cover.png").build();
    private ClanRole memberRole;

    @BeforeEach
    void setup() {
        memberRole = ClanRole.builder().id(20L).clan(clan).code(ClanRoleType.CLAN_MEMBER)
                .name("Synthetic member role").build();
        when(clans.findById(10L)).thenReturn(Optional.of(clan));
        when(users.findById(2L)).thenReturn(Optional.of(target));
        when(roles.findByClanIdAndCode(10L, ClanRoleType.CLAN_MEMBER)).thenReturn(Optional.of(memberRole));
        when(auth.caller()).thenReturn(owner);
        when(clans.save(any(Clan.class))).thenAnswer(call -> call.getArgument(0));
    }

    @Test
    void legacyMembershipWithoutStatusStillBlocksASecondMembership() {
        LocalDateTime joined = LocalDateTime.of(2026, 1, 2, 3, 4);
        ClanMembership existing = ClanMembership.builder().clan(clan).user(target).role(memberRole)
                .status(null).joinedAt(joined).build();
        when(memberships.findByUserIdAndClanId(2L, 10L)).thenReturn(Optional.of(existing));

        conflict("MEMBERSHIP_EXISTS", () -> service.addMember(10L, add()));

        assertThat(existing.getStatus()).isNull();
        assertThat(existing.getJoinedAt()).isEqualTo(joined);
        assertThat(existing.getRole()).isSameAs(memberRole);
        verify(memberships, never()).saveAndFlush(any());
        verify(roles, never()).findByClanIdAndCode(any(), any());
    }

    @ParameterizedTest
    @CsvSource(value = {
            "23505,uk_clan_memberships_user_clan,true",
            "23503,uk_clan_memberships_user_clan,false",
            "NULL,uk_clan_memberships_user_clan,false",
            "23505,NULL,false",
            "23505,uk_other_table,false",
            "23505,UK_CLAN_MEMBERSHIPS_USER_CLAN,true"
    }, nullValues = "NULL")
    void hibernateMembershipFailureNeedsBothUniqueStateAndMembershipConstraint(
            String state, String constraint, boolean membershipConflict) {
        SQLException sql = new SQLException("Synthetic database failure", state);
        ConstraintViolationException cause = new ConstraintViolationException("Synthetic constraint failure", sql, constraint);
        DataIntegrityViolationException failure = new DataIntegrityViolationException("Synthetic save failure", cause);
        when(memberships.saveAndFlush(any())).thenThrow(failure);

        if (membershipConflict) {
            conflict("ALREADY_MEMBER", () -> service.addMember(10L, add()));
        } else {
            assertThatThrownBy(() -> service.addMember(10L, add())).isSameAs(failure);
        }
        verify(memberships).saveAndFlush(any());
    }

    @Test
    void unnamedHibernateFailureCanStillIdentifyMembershipUniquenessFromItsSqlCause() {
        SQLException sql = new SQLException("uk_clan_memberships_user_clan", "23505");
        ConstraintViolationException cause = new ConstraintViolationException("Synthetic constraint failure", sql, null);
        when(memberships.saveAndFlush(any())).thenThrow(new DataIntegrityViolationException("Synthetic save failure", cause));

        conflict("ALREADY_MEMBER", () -> service.addMember(10L, add()));
    }

    @ParameterizedTest
    @NullAndEmptySource
    void uniqueSqlFailureWithoutAnIdentifiableConstraintIsNotReportedAsDuplicateMembership(String message) {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("Synthetic save failure",
                new SQLException(message, "23505"));
        when(memberships.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.addMember(10L, add())).isSameAs(failure);
    }

    @Test
    void constraintTextInANonSqlExceptionDoesNotFabricateAMembershipConflict() {
        DataIntegrityViolationException failure = new DataIntegrityViolationException("Synthetic save failure",
                new IllegalStateException("uk_clan_memberships_user_clan"));
        when(memberships.saveAndFlush(any())).thenThrow(failure);

        assertThatThrownBy(() -> service.addMember(10L, add())).isSameAs(failure);
    }

    @ParameterizedTest
    @ValueSource(strings = {"name", "description", "avatar", "cover"})
    void aClanPatchPreservesOmittedMetadataAndChecksAuthorityAfterLocking(String field) {
        UpdateClanRequest request = new UpdateClanRequest();
        switch (field) {
            case "name" -> request.setName("Updated clan");
            case "description" -> request.setDescription("Updated description");
            case "avatar" -> request.setAvatarUrl("https://example.test/new-avatar.png");
            case "cover" -> request.setCoverUrl("https://example.test/new-cover.png");
            default -> throw new AssertionError(field);
        }

        var response = service.updateClan(10L, request);

        assertThat(response.getName()).isEqualTo(field.equals("name") ? "Updated clan" : "Original clan");
        assertThat(response.getDescription()).isEqualTo(field.equals("description") ? "Updated description" : "Original description");
        assertThat(response.getAvatarUrl()).isEqualTo(field.equals("avatar")
                ? "https://example.test/new-avatar.png" : "https://example.test/avatar.png");
        assertThat(response.getCoverUrl()).isEqualTo(field.equals("cover")
                ? "https://example.test/new-cover.png" : "https://example.test/cover.png");
        assertThat(clan.getOwner()).isSameAs(owner);
        InOrder order = inOrder(em, auth, clans);
        order.verify(em).refresh(clan, LockModeType.PESSIMISTIC_WRITE);
        order.verify(auth).requireOwner(clan);
        order.verify(clans).save(clan);
    }

    @Test
    void aRejectedClanPatchDoesNotMutateMetadataOrPersist() {
        UpdateClanRequest request = new UpdateClanRequest();
        request.setName("Unauthorized change");
        doThrow(new AccessDeniedException("Forbidden")).when(auth).requireOwner(clan);

        assertThatThrownBy(() -> service.updateClan(10L, request)).isInstanceOf(AccessDeniedException.class);

        assertThat(clan.getName()).isEqualTo("Original clan");
        assertThat(clan.getOwner()).isSameAs(owner);
        verify(clans, never()).save(any());
        InOrder order = inOrder(em, auth);
        order.verify(em).refresh(clan, LockModeType.PESSIMISTIC_WRITE);
        order.verify(auth).requireOwner(clan);
    }

    @ParameterizedTest
    @CsvSource(value = {"NULL", "BANNED"}, nullValues = "NULL")
    void memberListingKeepsTheRequestedStatusClanAndPageMetadata(MembershipStatus filter) {
        Pageable page = PageRequest.of(1, 2);
        ClanMembership first = ClanMembership.builder().id(30L).clan(clan).user(target).role(memberRole)
                .status(filter == null ? MembershipStatus.ACTIVE : filter).build();
        ClanMembership second = ClanMembership.builder().id(31L).clan(clan).user(User.builder().id(3L).build())
                .role(memberRole).status(MembershipStatus.BANNED).build();
        var storedPage = new PageImpl<>(List.of(first, second), page, 5);
        if (filter == null) {
            when(memberships.findByClanId(10L, page)).thenReturn(storedPage);
        } else {
            when(memberships.findByClanIdAndStatus(10L, filter, page)).thenReturn(storedPage);
        }

        var response = service.getMembers(10L, filter, page);

        assertThat(response.getContent()).extracting(item -> item.getUserId()).containsExactly(2L, 3L);
        assertThat(response.getContent()).allSatisfy(item -> assertThat(item.getClanId()).isEqualTo(10L));
        assertThat(response.getContent()).extracting(item -> item.getStatus())
                .containsExactly(filter == null ? MembershipStatus.ACTIVE : filter, MembershipStatus.BANNED);
        assertThat(response.getPageNumber()).isEqualTo(1);
        assertThat(response.getPageSize()).isEqualTo(2);
        assertThat(response.getTotalElements()).isEqualTo(5);
        assertThat(response.getTotalPages()).isEqualTo(3);
        assertThat(response.isLast()).isFalse();
        verify(auth).requireOwner(clan);
        if (filter == null) {
            verify(memberships, never()).findByClanIdAndStatus(any(), any(), any());
        } else {
            verify(memberships, never()).findByClanId(any(), any());
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"members", "roles"})
    void membershipAndRoleDirectoriesAreNotQueriedWhenOwnershipIsDenied(String directory) {
        doThrow(new AccessDeniedException("Forbidden")).when(auth).requireOwner(clan);

        assertThatThrownBy(() -> {
            if (directory.equals("members")) {
                service.getMembers(10L, null, PageRequest.of(0, 20));
            } else {
                service.getRoles(10L);
            }
        }).isInstanceOf(AccessDeniedException.class);

        verifyNoInteractions(memberships, roles);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null-role", "revoked-manager"})
    void aVisibleMembershipWithoutACurrentManagerRoleDoesNotGrantManagement(String scenario) {
        when(auth.caller()).thenReturn(target);
        when(memberships.existsByUserIdAndClanIdAndStatus(2L, 10L, MembershipStatus.ACTIVE)).thenReturn(true);
        ClanMembership membership = ClanMembership.builder().clan(clan).user(target)
                .status(scenario.equals("revoked-manager") ? MembershipStatus.INACTIVE : MembershipStatus.ACTIVE)
                .role(scenario.equals("null-role") ? null
                        : ClanRole.builder().code(ClanRoleType.CLAN_MANAGER).build()).build();
        when(memberships.findByUserIdAndClanId(2L, 10L)).thenReturn(Optional.of(membership));

        var response = service.getClanById(10L);

        assertThat(response.isCanManageMemberProfiles()).isFalse();
        assertThat(response.isCanManageEvents()).isFalse();
        assertThat(response.isCanManagePosts()).isFalse();
        // The capability read must use the current membership, even when the preceding visibility read passed.
        InOrder order = inOrder(memberships);
        order.verify(memberships).existsByUserIdAndClanIdAndStatus(2L, 10L, MembershipStatus.ACTIVE);
        order.verify(memberships).findByUserIdAndClanId(2L, 10L);
    }

    @Test
    void anActiveMemberCanReadAnUnownedClanWithoutInheritingOwnershipCapabilities() {
        clan.setOwner(null);
        when(auth.caller()).thenReturn(target);
        when(memberships.existsByUserIdAndClanIdAndStatus(2L, 10L, MembershipStatus.ACTIVE)).thenReturn(true);
        when(memberships.findByUserIdAndClanId(2L, 10L)).thenReturn(Optional.of(ClanMembership.builder()
                .clan(clan).user(target).role(memberRole).status(MembershipStatus.ACTIVE).build()));

        var response = service.getClanById(10L);

        assertThat(response.getId()).isEqualTo(10L);
        assertThat(response.isCanManageMemberProfiles()).isFalse();
        assertThat(response.isCanManageEvents()).isFalse();
        assertThat(response.isCanManagePosts()).isFalse();
        assertThat(clan.getOwner()).isNull();
        verify(clans, never()).save(any());
    }

    @Test
    void creatingARoleWithoutADisplayNameUsesItsCodeWithinTheCurrentClan() {
        CreateClanRoleRequest request = new CreateClanRoleRequest();
        request.setClanId(10L);
        request.setCode(ClanRoleType.CLAN_MANAGER);
        when(roles.save(any(ClanRole.class))).thenAnswer(call -> call.getArgument(0));

        var response = service.createRole(request);

        assertThat(response.getClanId()).isEqualTo(10L);
        assertThat(response.getCode()).isEqualTo(ClanRoleType.CLAN_MANAGER);
        assertThat(response.getName()).isEqualTo("CLAN_MANAGER");
        InOrder order = inOrder(em, auth, roles);
        order.verify(em).refresh(clan, LockModeType.PESSIMISTIC_WRITE);
        order.verify(auth).requireOwner(clan);
        order.verify(roles).existsByClanIdAndCode(10L, ClanRoleType.CLAN_MANAGER);
        order.verify(roles).save(any(ClanRole.class));
    }

    @Test
    void anExistingRoleCodeCannotCreateASecondRole() {
        CreateClanRoleRequest request = new CreateClanRoleRequest();
        request.setClanId(10L);
        request.setCode(ClanRoleType.CLAN_MEMBER);
        request.setName("Replacement name");
        when(roles.existsByClanIdAndCode(10L, ClanRoleType.CLAN_MEMBER)).thenReturn(true);

        assertThatThrownBy(() -> service.createRole(request))
                .isInstanceOf(DuplicateResourceException.class)
                .hasMessage("Role CLAN_MEMBER already exists in clan 10");

        verify(roles, never()).save(any());
    }

    private AddClanMemberRequest add() {
        AddClanMemberRequest request = new AddClanMemberRequest();
        request.setUserId(2L);
        return request;
    }

    private void conflict(String code, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(BusinessException.class).satisfies(error -> {
            BusinessException business = (BusinessException) error;
            assertThat(business.getErrorCode()).isEqualTo(code);
            assertThat(business.getHttpStatus()).isEqualTo(HttpStatus.CONFLICT);
        });
    }
}
