package com.company.project.module.familytree.support;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class GenealogyImportInventoryFingerprintDecisionTest {
    private final ObjectMapper json = new ObjectMapper();
    private final GenealogyImportInventory inventory =
            new GenealogyImportInventory(mock(EntityManager.class), json);

    @Test
    void objectFingerprintIsIndependentOfInsertionOrderIncludingNestedObjects() {
        Map<String, Object> first = new LinkedHashMap<>();
        first.put("z", 9);
        first.put("nested", new LinkedHashMap<>(Map.of("b", 2, "a", 1)));
        first.put("a", "value");

        Map<String, Object> second = new LinkedHashMap<>();
        second.put("a", "value");
        second.put("nested", new LinkedHashMap<>(Map.of("a", 1, "b", 2)));
        second.put("z", 9);

        assertThat(inventory.hash(first)).isEqualTo(inventory.hash(second));
        assertThat(inventory.hash(first)).matches("[0-9a-f]{64}");
    }

    @Test
    void arrayOrderRemainsPartOfTheImportFingerprint() {
        ObjectNode first = json.createObjectNode();
        first.putArray("members").add(1).add(2).add(3);
        ObjectNode second = json.createObjectNode();
        second.putArray("members").add(3).add(2).add(1);

        assertThat(inventory.hash(first)).isNotEqualTo(inventory.hash(second));
    }

    @Test
    void scalarTypeDifferencesRemainPartOfTheFingerprint() {
        ObjectNode numeric = json.createObjectNode().put("value", 1);
        ObjectNode textual = json.createObjectNode().put("value", "1");
        ObjectNode bool = json.createObjectNode().put("value", true);

        assertThat(Set.of(
                inventory.hash(numeric),
                inventory.hash(textual),
                inventory.hash(bool))).hasSize(3);
    }

    @Test
    void idExtractionDeduplicatesButDoesNotInventMissingIds() {
        ArrayNode ids = json.createArrayNode().add(5).add(2).add(5).add(9);

        assertThat(GenealogyImportInventory.ids(ids)).containsExactlyInAnyOrder(2L, 5L, 9L);
        assertThat(GenealogyImportInventory.ids(json.createArrayNode())).isEmpty();
    }

    @Test
    void canonicalFingerprintHandlesMixedNestedArraysAndObjectsDeterministically() {
        ObjectNode first = json.createObjectNode();
        ArrayNode array = first.putArray("items");
        array.addObject().put("b", 2).put("a", 1);
        array.add("tail");

        ObjectNode second = json.createObjectNode();
        ArrayNode other = second.putArray("items");
        other.addObject().put("a", 1).put("b", 2);
        other.add("tail");

        assertThat(inventory.hash(first)).isEqualTo(inventory.hash(second));
    }
}
