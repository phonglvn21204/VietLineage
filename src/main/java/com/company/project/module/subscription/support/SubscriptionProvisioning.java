package com.company.project.module.subscription.support;

import com.company.project.module.audit.model.AuditEntry;
import com.company.project.module.audit.service.AuditLogService;
import com.company.project.module.subscription.entity.SubscriptionSettings;
import com.company.project.module.subscription.repository.SubscriptionSettingsRepository;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.PlatformRole;
import com.company.project.module.user.enums.UserStatus;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

@Component
@RequiredArgsConstructor
public class SubscriptionProvisioning implements ApplicationRunner {
    private final Environment environment;
    private final TransactionTemplate tx;
    private final SubscriptionSettingsRepository settings;
    private final EntityManager em;
    private final AuditLogService audits;

    @Override
    public void run(ApplicationArguments args) {
        if (environment.getProperty("app.subscription.initialize-settings", Boolean.class, false)) {
            tx.executeWithoutResult(status -> {
                if (settings.existsById(1L)) {
                    return;
                }
                int trees = environment.getProperty("app.subscription.free.max-trees", Integer.class, 100);
                int members = environment.getProperty("app.subscription.free.max-members", Integer.class, 100000);
                if (trees < 0 || trees > 1000000 || members < 0 || members > 1000000) {
                    throw new IllegalStateException("Invalid initial subscription limits");
                }
                SubscriptionSettings row = new SubscriptionSettings();
                row.setId(1L);
                row.setFreeMaxTrees(trees);
                row.setFreeMaxMembers(members);
                row.setNewOrdersEnabled(true);
                row.setRenewalsEnabled(true);
                row.setCheckoutTtlMinutes(15);
                settings.saveAndFlush(row);
                audits.append(new AuditEntry(null, "SUBSCRIPTION_SETTINGS_INITIALIZE", "SUBSCRIPTION_SETTINGS",
                        1L, Map.of("version", row.getVersion(), "source", "PROVISIONING")));
            });
        }
        String desired = environment.getProperty("app.platform-admin.set-role");
        if (desired != null) {
            if (!"none".equals(environment.getProperty("spring.main.web-application-type"))) {
                throw new IllegalStateException("Role provisioning requires an explicit non-web command");
            }
            Long id = environment.getRequiredProperty("app.platform-admin.user-id", Long.class);
            PlatformRole expected = PlatformRole.valueOf(environment.getRequiredProperty("app.platform-admin.expected-role"));
            PlatformRole next = PlatformRole.valueOf(desired);
            if (expected == next) {
                throw new IllegalStateException("Role provisioning must change the role");
            }
            tx.executeWithoutResult(status -> {
                User user = em.find(User.class, id, LockModeType.PESSIMISTIC_WRITE);
                if (user == null || user.getStatus() != UserStatus.ACTIVE || !user.isEmailVerified()
                        || user.getPlatformRole() != expected) {
                    throw new IllegalStateException("Role provisioning precondition failed");
                }
                user.setPlatformRole(next);
                audits.append(new AuditEntry(null, "PLATFORM_ROLE_CHANGE", "USER", id,
                        Map.of("fromRole", expected.name(), "toRole", next.name(), "source", "PROVISIONING")));
            });
        }
    }
}
