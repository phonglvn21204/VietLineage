package com.company.project.module.user.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.common.exception.ValidationException;
import com.company.project.common.response.PageResponse;
import com.company.project.common.security.PlatformAdminAccess;
import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.user.dto.request.AdminUserStatusCommand;
import com.company.project.module.user.dto.response.AdminUserResponse;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import com.company.project.module.user.service.AdminUserService;
import com.company.project.module.user.validator.AdminUserInput;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional
public class AdminUserServiceImpl implements AdminUserService {
    private final PlatformAdminAccess access;
    private final UserRepository userRepository;
    private final AuditLogService audit;
    private final EntityManager em;

    @Override
    public PageResponse<AdminUserResponse> users(int page, int size, String status, String role, String email) {
        access.require();
        AdminUserInput.page(page, size);
        AdminUserInput.searchEmail(email);
        UserStatus statusFilter = enumValue(status, UserStatus.class);
        PlatformRole roleFilter = enumValue(role, PlatformRole.class);
        String emailFilter = email == null || email.isBlank() ? null : email;
        var rows = userRepository.searchForAdministration(statusFilter, roleFilter, emailFilter,
                PageRequest.of(page, size, Sort.by("id").descending()));
        return PageResponse.from(rows, rows.getContent().stream().map(this::summary).toList());
    }

    @Override
    public AdminUserResponse user(Long id) {
        access.require();
        User user = userRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
        return detail(user);
    }

    /**
     * Ban/unban under a row-level write lock. The active-admin check runs on
     * the locked row so concurrent status/role writers serialize through the
     * same user lock; the changed account loses access on its next request
     * because the JWT filter reloads the user and requires ACTIVE.
     */
    @Override
    public AdminUserResponse changeStatus(Long id, AdminUserStatusCommand command) {
        Long actor = access.require().getId();
        if (id.equals(actor)) {
            throw conflict("ADMIN_USER_SELF_STATUS", "A platform administrator cannot change own status");
        }
        User target = userRepository.findLockedById(id)
                .orElseThrow(() -> new ResourceNotFoundException("User", id));
        UserStatus next = UserStatus.valueOf(command.status());
        UserStatus previous = target.getStatus();
        if (previous == next) {
            return detail(target);
        }
        if (target.getPlatformRole() == PlatformRole.PLATFORM_ADMIN && previous == UserStatus.ACTIVE
                && next != UserStatus.ACTIVE) {
            long remaining = userRepository.countByPlatformRoleAndStatusAndIdNot(
                    PlatformRole.PLATFORM_ADMIN, UserStatus.ACTIVE, id);
            if (remaining == 0) {
                throw conflict("ADMIN_USER_LAST_ADMIN",
                        "The last active platform administrator cannot be deactivated");
            }
        }
        target.setStatus(next);
        userRepository.saveAndFlush(target);
        audit.append(new AuditEntry(actor, "ADMIN_USER_STATUS_UPDATE", "USER", id,
                java.util.Map.of("from", previous.name(), "to", next.name(), "reason", command.reasonCode())));
        return detail(target);
    }

    private AdminUserResponse summary(User user) {
        return new AdminUserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getStatus(),
                user.getPlatformRole(), user.isEmailVerified(), user.getCreatedAt(), user.getUpdatedAt(), null);
    }

    private AdminUserResponse detail(User user) {
        Long ownedClans = em.createQuery("select count(c) from Clan c where c.owner.id = :id", Long.class)
                .setParameter("id", user.getId()).getSingleResult();
        Long activeMemberships = em.createQuery(
                "select count(m) from ClanMembership m where m.user.id = :id and m.status = :active", Long.class)
                .setParameter("id", user.getId()).setParameter("active", MembershipStatus.ACTIVE).getSingleResult();
        Long orders = em.createQuery("select count(o) from SubscriptionOrder o where o.buyer.id = :id", Long.class)
                .setParameter("id", user.getId()).getSingleResult();
        return new AdminUserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getStatus(),
                user.getPlatformRole(), user.isEmailVerified(), user.getCreatedAt(), user.getUpdatedAt(),
                new AdminUserResponse.Counts(ownedClans, activeMemberships, orders));
    }

    private <E extends Enum<E>> E enumValue(String raw, Class<E> type) {
        if (raw == null || raw.isBlank()) {
            return null;
        }
        try {
            return Enum.valueOf(type, raw);
        } catch (IllegalArgumentException ex) {
            throw new ValidationException("Invalid admin user filter");
        }
    }

    private static BusinessException conflict(String code, String message) {
        return new BusinessException(code, message, HttpStatus.CONFLICT);
    }
}
