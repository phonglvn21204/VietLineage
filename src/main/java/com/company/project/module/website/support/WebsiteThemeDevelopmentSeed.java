package com.company.project.module.website.support;

import javax.sql.DataSource;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.datasource.init.ResourceDatabasePopulator;
import org.springframework.stereotype.Component;

/** The supported in-memory development mode has no Flyway; PostgreSQL uses versioned migrations. */
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "spring.datasource.driver-class-name", havingValue = "org.h2.Driver")
public class WebsiteThemeDevelopmentSeed implements ApplicationRunner {
    private final DataSource source;

    @Override
    public void run(ApplicationArguments arguments) throws Exception {
        try (var connection = source.getConnection()) {
            if (!connection.getMetaData().getURL().startsWith("jdbc:h2:mem:")) {
                return;
            }
        }
        new ResourceDatabasePopulator(new ClassPathResource("db/dev/website_themes.sql")).execute(source);
    }
}
