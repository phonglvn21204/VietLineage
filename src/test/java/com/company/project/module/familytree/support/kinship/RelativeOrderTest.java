package com.company.project.module.familytree.support.kinship;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class RelativeOrderTest {
    @ParameterizedTest
    @CsvSource({"OLDER, YOUNGER", "YOUNGER, OLDER", "UNKNOWN, UNKNOWN", "CONFLICT, CONFLICT"})
    void reverseKeepsTheDefinedOrderSemantics(RelativeOrder value, RelativeOrder reversed) {
        assertThat(value.reverse()).isEqualTo(reversed);
    }
}
