package com.company.project.module.geocoding.config;

import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;

/**
 * Dedicated Goong REST client; never use the frontend Maptiles key here.
 */
@Configuration
public class GoongRestClientConfig {

    @Bean("goongRestTemplate")
    RestTemplate goongRestTemplate(RestTemplateBuilder builder) {
        return builder
                .setConnectTimeout(Duration.ofSeconds(3))
                .setReadTimeout(Duration.ofSeconds(5))
                .build();
    }
}

