package com.company.project.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI + OpenAPI description (no auth yet, all endpoints public).
 * UI: /swagger-ui.html — JSON: /v3/api-docs
 */
@Configuration
public class OpenApiConfig {

    @Bean
    public OpenAPI vietLineageOpenAPI() {
        return new OpenAPI()
                .info(new Info()
                        .title("VietLineage API")
                        .version("0.0.1")
                        .description("VietLineage - Nen tang gia pha so va quan ly ho toc Viet Nam"));
    }
}
