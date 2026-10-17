package com.company.project.module.website;

import com.company.project.module.website.support.LocalSharingTransport;
import jakarta.servlet.http.MappingMatch;
import org.apache.coyote.http11.AbstractHttp11Protocol;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcBuilderCustomizer;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.web.embedded.tomcat.TomcatServletWebServerFactory;
import org.springframework.boot.web.server.WebServerFactoryCustomizer;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.mock.web.MockHttpServletMapping;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

@TestConfiguration
public class LocalSharingHttpConfiguration {
    @Bean
    MockMvcBuilderCustomizer localDispatcherMapping() {
        // MockMvc shares a real servlet context here; security needs its registered servlet name.
        return builder -> builder.defaultRequest(get("/").with(request -> {
            request.setHttpServletMapping(new MockHttpServletMapping("", "", "dispatcherServlet", MappingMatch.DEFAULT));
            return request;
        }));
    }

    @Bean
    LocalSharingTransport localSharingTransport() {
        return new LocalSharingTransport();
    }

    @Bean
    FilterRegistrationBean<LocalSharingTransport> localTransportRegistration(LocalSharingTransport filter) {
        var registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE);
        return registration;
    }

    @Bean
    WebServerFactoryCustomizer<TomcatServletWebServerFactory> localConnectorLimits() {
        return factory -> factory.addConnectorCustomizers(connector -> {
            if (!(connector.getProtocolHandler() instanceof AbstractHttp11Protocol<?> protocol)) {
                throw new IllegalStateException("Local HTTP protocol required");
            }
            protocol.setMaxHttpRequestHeaderSize(8192);
            protocol.setConnectionTimeout(5000);
            protocol.setConnectionUploadTimeout(5000);
            protocol.setDisableUploadTimeout(false);
        });
    }
}
