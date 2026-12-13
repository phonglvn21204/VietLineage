package com.company.project.module.subscription.support;

import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.ApplicationArguments;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SubscriptionProvisioningDecisionTest {
    @Test
    void settingsInitializationIsOptInIdempotentAndAudited() {
        Fixture f = fixture();
        f.provisioning.run(mock(ApplicationArguments.class));
        verify(f.settings, never()).saveAndFlush(any());
        f.environment.setProperty("app.subscription.initialize-settings", "true");
        when(f.settings.existsById(1L)).thenReturn(true);
        f.provisioning.run(mock(ApplicationArguments.class));
        verify(f.settings, never()).saveAndFlush(any());
        when(f.settings.existsById(1L)).thenReturn(false);
        f.environment.setProperty("app.subscription.free.max-trees", "0");
        f.environment.setProperty("app.subscription.free.max-members", "1000000");
        when(f.settings.saveAndFlush(any())).thenAnswer(call -> {
            SubscriptionSettings row = call.getArgument(0);
            row.setVersion(0L);
            return row;
        });
        f.provisioning.run(mock(ApplicationArguments.class));
        org.mockito.ArgumentCaptor<SubscriptionSettings> saved = org.mockito.ArgumentCaptor.forClass(SubscriptionSettings.class);
        verify(f.settings).saveAndFlush(saved.capture());
        assertThat(saved.getValue().getFreeMaxTrees()).isZero();
        assertThat(saved.getValue().getFreeMaxMembers()).isEqualTo(1000000);
        verify(f.audits).append(any());
    }

    @Test
    void initialLimitsRejectNegativeAndExcessiveValues() {
        for (String[] limits : new String[][]{{"-1", "1"}, {"1000001", "1"},
                {"1", "-1"}, {"1", "1000001"}}) {
            Fixture f = fixture();
            f.environment.setProperty("app.subscription.initialize-settings", "true");
            f.environment.setProperty("app.subscription.free.max-trees", limits[0]);
            f.environment.setProperty("app.subscription.free.max-members", limits[1]);
            assertThatThrownBy(() -> f.provisioning.run(mock(ApplicationArguments.class)))
                    .isInstanceOf(IllegalStateException.class).hasMessageContaining("Invalid initial");
            verify(f.settings, never()).saveAndFlush(any());
        }
    }

    @Test
    void roleChangeRequiresExplicitOfflineCommandAndActualChange() {
        Fixture f = fixture();
        f.environment.setProperty("app.platform-admin.set-role", "PLATFORM_ADMIN");
        assertThatThrownBy(() -> f.provisioning.run(mock(ApplicationArguments.class)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("non-web");
        f.environment.setProperty("spring.main.web-application-type", "none");
        f.environment.setProperty("app.platform-admin.user-id", "7");
        f.environment.setProperty("app.platform-admin.expected-role", "PLATFORM_ADMIN");
        assertThatThrownBy(() -> f.provisioning.run(mock(ApplicationArguments.class)))
                .isInstanceOf(IllegalStateException.class).hasMessageContaining("change the role");
    }

    @Test
    void roleChangeRejectsMissingInactiveUnverifiedOrUnexpectedAccount() {
        for (String scenario : new String[]{"missing", "inactive", "unverified", "wrong-role"}) {
            Fixture f = roleFixture();
            User user = new User();
            user.setStatus(UserStatus.ACTIVE);
            user.setEmailVerified(true);
            user.setPlatformRole(PlatformRole.USER);
            switch (scenario) {
                case "missing" -> user = null;
                case "inactive" -> user.setStatus(UserStatus.INACTIVE);
                case "unverified" -> user.setEmailVerified(false);
                case "wrong-role" -> user.setPlatformRole(PlatformRole.PLATFORM_ADMIN);
                default -> throw new AssertionError(scenario);
            }
            when(f.em.find(User.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(user);
            assertThatThrownBy(() -> f.provisioning.run(mock(ApplicationArguments.class)))
                    .as(scenario).isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("precondition failed");
            verify(f.audits, never()).append(any());
        }
    }

    @Test
    void offlineRoleChangeLocksUserAndAuditsTransition() {
        Fixture f = roleFixture();
        User user = new User();
        user.setStatus(UserStatus.ACTIVE);
        user.setEmailVerified(true);
        user.setPlatformRole(PlatformRole.USER);
        when(f.em.find(User.class, 7L, LockModeType.PESSIMISTIC_WRITE)).thenReturn(user);
        f.provisioning.run(mock(ApplicationArguments.class));
        assertThat(user.getPlatformRole()).isEqualTo(PlatformRole.PLATFORM_ADMIN);
        verify(f.audits).append(any());
    }

    private Fixture roleFixture() {
        Fixture f = fixture();
        f.environment.setProperty("app.platform-admin.set-role", "PLATFORM_ADMIN");
        f.environment.setProperty("spring.main.web-application-type", "none");
        f.environment.setProperty("app.platform-admin.user-id", "7");
        f.environment.setProperty("app.platform-admin.expected-role", "USER");
        return f;
    }

    @SuppressWarnings("unchecked")
    private Fixture fixture() {
        MockEnvironment environment = new MockEnvironment();
        TransactionTemplate tx = mock(TransactionTemplate.class);
        doAnswer(call -> {
            Consumer<TransactionStatus> action = call.getArgument(0);
            action.accept(mock(TransactionStatus.class));
            return null;
        }).when(tx).executeWithoutResult(any());
        SubscriptionSettingsRepository settings = mock(SubscriptionSettingsRepository.class);
        EntityManager em = mock(EntityManager.class);
        AuditLogService audits = mock(AuditLogService.class);
        return new Fixture(environment, settings, em, audits,
                new SubscriptionProvisioning(environment, tx, settings, em, audits));
    }

    private record Fixture(MockEnvironment environment, SubscriptionSettingsRepository settings,
            EntityManager em, AuditLogService audits, SubscriptionProvisioning provisioning) {
    }
}
