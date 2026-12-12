package com.company.project.module.clan.validator;

import com.company.project.common.exception.BadRequestException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.math.BigInteger;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class HeritageAndSuccessionBoundaryTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    @ParameterizedTest
    @ValueSource(strings = {"MISSING_VERSION", "NULL_VERSION", "NEGATIVE_VERSION", "DECIMAL_VERSION", "BIG_VERSION", "UNKNOWN_FIELD", "WRONG_REFERENCE", "REFERENCE_ZERO", "REFERENCE_OVERFLOW", "TEXT_TYPE", "TOO_LONG_TEXT", "IDS_TYPE", "IDS_DUPLICATE", "IDS_NULL_ITEM", "IDS_ZERO", "IDS_OVERFLOW", "IDS_DECIMAL", "IDS_TOO_MANY"})
    void heritagePatchRejectsAmbiguousShapeWithoutDroppingFields(String scenario) {
        var body = JSON.createObjectNode().put("expectedVersion", 0);
        switch (scenario) {
            case "MISSING_VERSION" -> body.remove("expectedVersion");
            case "NULL_VERSION" -> body.putNull("expectedVersion");
            case "NEGATIVE_VERSION" -> body.put("expectedVersion", -1);
            case "DECIMAL_VERSION" -> body.put("expectedVersion", 1.5);
            case "BIG_VERSION" -> body.put("expectedVersion", new BigInteger("9223372036854775808"));
            case "UNKNOWN_FIELD" -> body.put("ownerId", 1);
            case "WRONG_REFERENCE" -> body.put("founderMemberId", "1");
            case "REFERENCE_ZERO" -> body.put("founderMemberId", 0);
            case "REFERENCE_OVERFLOW" -> body.put("founderMemberId", new BigInteger("9223372036854775808"));
            case "TEXT_TYPE" -> body.put("founderNote", 1);
            case "TOO_LONG_TEXT" -> body.put("founderNote", "x".repeat(2001));
            case "IDS_TYPE" -> body.put("templeLocationIds", "1");
            case "IDS_DUPLICATE" -> body.putArray("templeLocationIds").add(1).add(1);
            case "IDS_NULL_ITEM" -> body.putArray("templeLocationIds").addNull();
            case "IDS_ZERO" -> body.putArray("templeLocationIds").add(0);
            case "IDS_OVERFLOW" -> body.putArray("templeLocationIds").add(new BigInteger("9223372036854775808"));
            case "IDS_DECIMAL" -> body.putArray("templeLocationIds").add(1.5);
            case "IDS_TOO_MANY" -> {
                var ids = body.putArray("templeLocationIds");
                for (int i = 1; i <= 51; i++) {
                    ids.add(i);
                }
            }
            default -> throw new IllegalArgumentException(scenario);
        }
        assertThatThrownBy(() -> ClanHeritageInput.patch(body, JSON)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void optionalHeritageFieldsRetainExplicitNullAndEmptyCollectionSemantics() {
        var body = JSON.createObjectNode().put("expectedVersion", Long.MAX_VALUE).put("founderNote", "   ")
                .putNull("founderMemberId").putNull("templeLocationIds");
        var parsed = ClanHeritageInput.patch(body, JSON);
        assertThat(parsed.founderNote()).isNull();
        assertThat(parsed.founderMemberId()).isNull();
        assertThat(parsed.templeLocationIds()).isEmpty();
        assertThat(parsed.providedFields()).contains("founderNote", "founderMemberId", "templeLocationIds");
        assertThatCode(() -> ClanHeritageInput.object(JSON.createObjectNode(), Set.of())).doesNotThrowAnyException();
        assertThatThrownBy(() -> ClanHeritageInput.object(null, Set.of())).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> ClanHeritageInput.object(JSON.createArrayNode(), Set.of())).isInstanceOf(BadRequestException.class);
    }

    @ParameterizedTest
    @CsvSource(value = {"plan,{}", "head,{}", "create,{}", "amend,{}", "confirm,{}", "object,{}", "resolve,{}", "cancel,{}", "plan-accept,{}"}, delimiter = ',')
    void successionActionsRequireTheirOwnDecisionInputs(String action, String ignored) {
        ObjectNode body = JSON.createObjectNode();
        if (!action.equals("create")) {
            body.put("expectedVersion", 0);
        }
        assertThatThrownBy(() -> SuccessionInput.parse(body, action)).isInstanceOf(BadRequestException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "1", "\"true\""})
    void successionBooleanAttestationsCannotBeCoerced(String value) throws Exception {
        var body = JSON.createObjectNode().put("expectedVersion", 0).put("decision", "CONFIRM");
        body.set("evidenceVerified", JSON.readTree(value));
        assertThatThrownBy(() -> SuccessionInput.parse(body, "confirm")).isInstanceOf(BadRequestException.class);
    }

    @Test
    void acceptedSuccessionShapesKeepIndependentChoicesAndAttestations() throws Exception {
        var accepted = SuccessionInput.parse(JSON.readTree("{\"expectedVersion\":0,\"choice\":\"BACKUP\",\"accept\":false}"), "plan-accept");
        assertThat(accepted.choice()).isEqualTo("BACKUP");
        assertThat(accepted.accept()).isFalse();
        var decision = SuccessionInput.parse(JSON.readTree("{\"expectedVersion\":0,\"decision\":\"REJECT\",\"evidenceVerified\":false,\"backupVerified\":true}"), "confirm");
        assertThat(decision.evidenceVerified()).isFalse();
        assertThat(decision.backupVerified()).isTrue();
        assertThat(SuccessionInput.parse(JSON.createObjectNode().put("expectedVersion", 0), "execute").expectedVersion()).isZero();
        assertThatThrownBy(() -> SuccessionInput.upload(JSON.createObjectNode().put("expectedVersion", 0).put("contentType", "image/png")))
                .isInstanceOf(BadRequestException.class);
    }
}
