package com.company.project.module.website;

import com.company.project.module.website.support.ConfiguredWebsiteSharingPolicy;
import com.company.project.module.website.support.UnapprovedWebsiteSharingPolicy;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import com.company.project.module.website.support.WebsiteSharingConfiguration;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import java.util.Base64;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ConfiguredWebsiteSharingPolicyTest {
    private static final String KEY = Base64.getEncoder().encodeToString(new byte[32]);
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withUserConfiguration(ConfiguredWebsiteSharingPolicy.class, UnapprovedWebsiteSharingPolicy.class,
                    WebsiteSharingConfiguration.class);

    @Test
    void defaultRemainsClosedAndHasNoTransportRegistration() {
        context.run(c -> {
            assertThat(c).hasSingleBean(WebsiteSharingPolicy.class).hasBean("unapprovedWebsiteSharingPolicy")
                    .doesNotHaveBean("websiteRequestLimits");
            assertThatThrownBy(() -> c.getBean(WebsiteSharingPolicy.class).requireApproved()).isInstanceOf(WebsiteException.class);
        });
    }

    @Test
    void enabledPolicyRequiresAValidIndependentKey() {
        for (String key : new String[]{"", "invalid!", Base64.getEncoder().encodeToString(new byte[31])}) {
            context.withPropertyValues("app.website.sharing.enabled=true", "app.website.sharing.limiter-key=" + key)
                    .run(c -> assertThat(c).hasFailed());
        }
        assertThatThrownBy(() -> new ConfiguredWebsiteSharingPolicy(KEY, false, KEY, "otp"))
                .isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> new ConfiguredWebsiteSharingPolicy(KEY, false, "jwt", KEY))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void enabledProtectedPolicyIsUniqueAndRegistersTransport() {
        context.withPropertyValues("app.website.sharing.enabled=true", "app.website.sharing.limiter-key=" + KEY)
                .run(c -> {
                    assertThat(c).hasSingleBean(WebsiteSharingPolicy.class).hasBean("websiteRequestLimits")
                            .hasBean("websiteConnectorLimits");
                    var policy = c.getBean(WebsiteSharingPolicy.class);
                    policy.requireAudience(null, WebsiteVisibility.PROTECTED, "title", "text");
                    assertThat(policy.publicDisabled()).isTrue();
                    assertThatThrownBy(() -> policy.requireAudience(null, WebsiteVisibility.PUBLIC, "title", "text"))
                            .isInstanceOf(WebsiteException.class);
                });
    }

    @Test
    void publicOptInKeyCopiesAndClosure() {
        var policy = new ConfiguredWebsiteSharingPolicy(KEY, true, "jwt", "otp");
        policy.requireAudience(null, WebsiteVisibility.PUBLIC, "title", "text");
        assertThat(policy.publicDisabled()).isFalse();
        byte[] copy = policy.limiterSecret();
        copy[0] = 7;
        assertThat(policy.limiterSecret()[0]).isZero();
        policy.close();
        assertThatThrownBy(policy::limiterSecret).isInstanceOf(WebsiteException.class);
    }

    @Test
    void unreviewedForwardingCannotSelectPeer() {
        assertThatThrownBy(() -> new WebsiteSharingConfiguration("FRAMEWORK"))
                .isInstanceOf(IllegalStateException.class);
    }
}
