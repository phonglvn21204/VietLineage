package com.company.project.module.moderation;

import com.company.project.module.moderation.dto.request.ConcludeReportRequest;
import com.company.project.module.moderation.dto.request.CreateReportRequest;
import com.company.project.module.moderation.dto.request.StartReportReviewRequest;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.support.UnapprovedReportPolicy;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ReportInputTest {
    private static final String VALID = "{\"requestId\":\"a633a376-9f6d-42c3-b385-f1cbec595ae6\","
            + "\"target\":{\"type\":\"FAMILY_MEMBER\",\"treeId\":1,\"memberId\":2},"
            + "\"reasonCode\":\"OTHER\",\"description\":\"abcdefghij\",\"concernsOwner\":false}";

    @ParameterizedTest
    @ValueSource(strings = {"[]", "null", "{}", "true", "{", "{\"requestId\":null}", "{\"x\":1}"})
    void rejectsNonCreateObjects(String raw) {
        assertThatThrownBy(() -> CreateReportRequest.parse(raw)).isInstanceOf(ReportException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"treeId\":\"1\"", "\"treeId\":0", "\"treeId\":-1", "\"treeId\":1.0",
            "\"treeId\":9223372036854775808", "\"treeId\":null", "\"treeId\":true"})
    void rejectsCoercedOrInvalidIds(String replacement) {
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID.replace("\"treeId\":1", replacement))).isInstanceOf(ReportException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"reporterId\":1", "\"reviewerId\":1", "\"status\":\"RESOLVED\"", "\"version\":0",
            "\"ownerId\":1", "\"requestId\":\"a633a376-9f6d-42c3-b385-f1cbec595ae6\""})
    void rejectsUnknownAndDuplicateFields(String addition) {
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID.replaceFirst("\\{", "{" + addition + ",")))
                .isInstanceOf(ReportException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"description\":null", "\"description\":1", "\"description\":\"short\"",
            "\"description\":\"          \"", "\"description\":\"abcdefghi\\u0000j\"",
            "\"description\":\"abcdefghi\\ud800j\"", "\"description\":\"abcdefghi\\udc00j\""})
    void rejectsInvalidDescription(String replacement) {
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID.replace("\"description\":\"abcdefghij\"", replacement)))
                .isInstanceOf(ReportException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"\"concernsOwner\":\"false\"", "\"concernsOwner\":0", "\"concernsOwner\":null"})
    void rejectsBooleanCoercion(String replacement) {
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID.replace("\"concernsOwner\":false", replacement)))
                .isInstanceOf(ReportException.class);
    }

    @Test
    void preservesPlainTextNormalizesUnicodeEdgesAndDoesNotFingerprintRequestId() {
        CreateReportRequest request = CreateReportRequest.parse(VALID.replace("abcdefghij", "\\u00a0abcdefghij\\u3000"));
        assertThat(request.description()).isEqualTo("abcdefghij");
        assertThat(request.semanticInput().has("requestId")).isFalse();
        assertThat(request.semanticInput()).isEqualTo(CreateReportRequest.parse(VALID).semanticInput());
    }

    @Test
    void rejectsTrailingJsonAndOversizedBody() {
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID + "{}" )).isInstanceOf(ReportException.class);
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID + " ".repeat(8192))).isInstanceOf(ReportException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"EVENT", "USER", "DONATION", "MEDIA", "family_member", "1"})
    void rejectsUnsupportedDiscriminators(String type) {
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID.replace("FAMILY_MEMBER", type))).isInstanceOf(ReportException.class);
    }

    @Test
    void rejectsMixedSelectorsAndReasons() {
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID.replace("\"memberId\":2", "\"memberId\":2,\"postSlug\":\"synthetic\"")))
                .isInstanceOf(ReportException.class);
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID.replace("OTHER", "CONTENT_INACCURACY"))).isInstanceOf(ReportException.class);
        assertThatThrownBy(() -> CreateReportRequest.parse(VALID.replace("\"OTHER\"", "0"))).isInstanceOf(ReportException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"-1", "\"0\"", "0.0", "null", "true", "9223372036854775808"})
    void rejectsInvalidVersions(String value) {
        assertThatThrownBy(() -> StartReportReviewRequest.parse("{\"expectedVersion\":" + value + ",\"expectedTargetVersion\":0}"))
                .isInstanceOf(ReportException.class);
    }

    @Test
    void conclusionRequiresTypedDecisionOutcomeAndNote() {
        String valid = "{\"expectedVersion\":1,\"expectedTargetVersion\":0,\"decision\":\"REJECTED\","
                + "\"outcomeCode\":\"NO_VIOLATION\",\"note\":\"Synthetic reviewer note\"}";
        assertThat(ConcludeReportRequest.parse(valid).actionReference()).isNull();
        assertThatThrownBy(() -> ConcludeReportRequest.parse(valid.replace("NO_VIOLATION", "ACTION_VERIFIED"))).isInstanceOf(ReportException.class);
        assertThatThrownBy(() -> ConcludeReportRequest.parse(valid.replace("REJECTED", "PENDING"))).isInstanceOf(ReportException.class);
        assertThatThrownBy(() -> ConcludeReportRequest.parse(valid.replace("Synthetic reviewer note", "x"))).isInstanceOf(ReportException.class);
    }

    @Test
    void runtimePolicyHasNoKeyIntakeActionOrSufficientCoverage() {
        UnapprovedReportPolicy policy = new UnapprovedReportPolicy();
        assertThatThrownBy(() -> policy.requireIntake(1L, 1L)).isInstanceOf(ReportException.class);
        assertThatThrownBy(policy::currentKeyId).isInstanceOf(ReportException.class);
        assertThat(policy.supportsAction("SYNTHETIC_TEST_ACTION")).isFalse();
        assertThat(policy.assess(null).provenance().name()).isEqualTo("UNKNOWN");
        assertThat(policy.verifyAction(null, 0, null)).isEmpty();
    }
}
