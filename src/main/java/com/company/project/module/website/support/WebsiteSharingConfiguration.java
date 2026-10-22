package com.company.project.module.website.support;

import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

@Configuration
@ConditionalOnProperty(name = "app.website.sharing.enabled", havingValue = "true")
public class WebsiteSharingConfiguration {
    public WebsiteSharingConfiguration(@Value("${server.forward-headers-strategy:NONE}") String forwarding) {
        // Use the direct peer until a trusted proxy configuration is implemented and verified.
        if (!"NONE".equalsIgnoreCase(forwarding)) {
            throw new IllegalStateException("Website sharing requires forward-headers-strategy=NONE");
        }
    }

    @Bean
    FilterRegistrationBean<WebsiteRequestLimits> websiteRequestLimits() {
        var registration = new FilterRegistrationBean<>(new WebsiteRequestLimits());
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> websiteConnectorLimits() {
        return factory -> factory.addConnectorCustomizers(connector -> {
            if (!(connector.getProtocolHandler() instanceof AbstractHttp11Protocol<?> protocol)) {
                throw new IllegalStateException("Website sharing requires the HTTP connector");
            }
            protocol.setMaxHttpRequestHeaderSize(8192);
            protocol.setConnectionTimeout(5000);
            protocol.setConnectionUploadTimeout(5000);
            protocol.setDisableUploadTimeout(false);
        });
    }
}
