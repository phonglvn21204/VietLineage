package com.company.project.support;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import org.flywaydb.core.api.MigrationVersion;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.assertj.core.api.Assertions.assertThat;

/** Compares installed history to the actual SQL inventory, including newly added migrations. */
public final class MigrationHistoryAssertions {
    private MigrationHistoryAssertions() {}

    public static void matchesSqlInventory(JdbcTemplate jdbc, String... locations) throws IOException {
        var expected = new ArrayList<String>();
        var resolver = new PathMatchingResourcePatternResolver();
        for (String location : locations) {
            for (var resource : resolver.getResources(location + "/V*__*.sql")) {
                expected.add(resource.getFilename());
            }
        }
        expected.sort(Comparator.comparing(script -> MigrationVersion.fromVersion(
                script.substring(1, script.indexOf("__")))));
        assertThat(expected).isNotEmpty().doesNotHaveDuplicates();
        List<String> installed = jdbc.queryForList(
                "select script from flyway_schema_history order by installed_rank", String.class);
        assertThat(installed).containsExactlyElementsOf(expected);
        assertThat(jdbc.queryForObject("select count(*) from flyway_schema_history "
                + "where not success or type<>'SQL' or version is null", Long.class)).isZero();
        assertThat(jdbc.queryForList("select version from flyway_schema_history order by installed_rank", String.class))
                .containsExactlyElementsOf(expected.stream()
                        .map(script -> script.substring(1, script.indexOf("__"))).toList());
    }
}
