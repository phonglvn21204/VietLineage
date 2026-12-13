package com.company.project.module.familytree.service.impl;

import com.company.project.module.familytree.dto.request.GenealogyImportCommands;
import com.company.project.module.familytree.service.FamilyRelationshipInvariantService;
import com.company.project.module.familytree.support.GenealogyImportAccess;
import com.company.project.module.familytree.support.GenealogyImportInventory;
import com.company.project.module.familytree.support.GenealogyImportProfiles;
import com.company.project.module.familytree.support.kinship.VietnamConsanguinityChecker;
import com.company.project.module.subscription.service.SubscriptionEntitlementService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

class GenealogyImportPlanningDocumentBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();
    private final GenealogyImportPlanning planning = new GenealogyImportPlanning(
            mock(GenealogyImportInventory.class),
            mock(GenealogyImportAccess.class),
            mock(GenealogyImportProfiles.class),
            mock(FamilyRelationshipInvariantService.class),
            mock(VietnamConsanguinityChecker.class),
            mock(SubscriptionEntitlementService.class),
            mock(EntityManager.class),
            json);

    @Test
    void nullStoredDocumentReadsAsEmptyObjectInsteadOfNull() {
        var document = planning.read(null);

        assertThat(document.isObject()).isTrue();
        assertThat(document.size()).isZero();
    }

    @Test
    void validDisclosureRoundTripsWithoutChangingBusinessFields() {
        var disclosure = new GenealogyImportCommands.Disclosure(
                7,
                "TARGET",
                91L,
                List.of("fullName", "birthDate"),
                List.of(11L, 12L),
                List.of(21L),
                List.of());

        String stored = planning.write(disclosure);
        var decoded = planning.decode(stored, GenealogyImportCommands.Disclosure.class);

        assertThat(decoded).isEqualTo(disclosure);
        assertThat(planning.read(stored).path("expectedVersion").asLong()).isEqualTo(7);
        assertThat(planning.read(stored).path("side").asText()).isEqualTo("TARGET");
    }

    @Test
    void corruptedStoredDocumentFailsClosedWithStorageSpecificError() {
        assertThatThrownBy(() -> planning.read("{not-json"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Invalid stored import document");
    }

    @Test
    void decodeConvertsStoredShapeMismatchIntoInvalidImportInput() {
        assertThatThrownBy(() -> planning.decode(
                "{\"expectedVersion\":\"wrong\",\"side\":{}}",
                GenealogyImportCommands.Disclosure.class))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Invalid genealogy import payload");
    }

    @Test
    void decodeAlsoConvertsMalformedStoredJsonIntoInvalidImportInput() {
        assertThatThrownBy(() -> planning.decode(
                "{not-json", GenealogyImportCommands.Disclosure.class))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Invalid genealogy import");
    }

    @Test
    void serializationFailureDoesNotLeakPartiallyWrittenImportDocument() {
        SelfReference value = new SelfReference();
        value.self = value;

        assertThatThrownBy(() -> planning.write(value))
                .isInstanceOf(IllegalStateException.class)
                .hasMessage("Cannot serialize import document");
    }

    static final class SelfReference {
        public SelfReference self;
    }
}
