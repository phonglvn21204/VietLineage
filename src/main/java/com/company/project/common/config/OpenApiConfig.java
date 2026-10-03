package com.company.project.common.config;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Swagger UI + OpenAPI description with Bearer (access token) auth.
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
                        .description("VietLineage - Nen tang gia pha so va quan ly ho toc Viet Nam"))
                .components(new Components().addSecuritySchemes("bearerAuth",
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT")
                                .description("Paste the ACCESS token (login response), not the refresh token")))
                .addSecurityItem(new SecurityRequirement().addList("bearerAuth"));
    }
}

