package com.company.project.module.familytree.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.ProposalAction;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;

class RequestValueEqualityTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void mergeRequestEqualityIncludesEveryDecisionAndVersion() {
        check(MemberMergeRequest::new,
                variant(r -> r.setSourceMemberId(1L), r -> r.setSourceMemberId(2L)),
                variant(r -> r.setTargetMemberId(1L), r -> r.setTargetMemberId(2L)),
                variant(r -> r.setExpectedTreeVersion(1L), r -> r.setExpectedTreeVersion(2L)),
                variant(r -> r.setExpectedSourceVersion(1L), r -> r.setExpectedSourceVersion(2L)),
                variant(r -> r.setExpectedTargetVersion(1L), r -> r.setExpectedTargetVersion(2L)),
                variant(r -> r.setPreferSourceFields(Set.of("name")), r -> r.setPreferSourceFields(Set.of("email"))),
                variant(r -> r.setRevokeSourceConsent(true), r -> r.setRevokeSourceConsent(false)));
    }

    @Test
    void proposalRequestEqualityIncludesActionTargetAndContent() {
        check(ProposalRequest::new,
                variant(r -> r.setAction(ProposalAction.PATCH_MEMBER), r -> r.setAction(ProposalAction.PATCH_RELATIONSHIP)),
                variant(r -> r.setTargetId(1L), r -> r.setTargetId(2L)),
                variant(r -> r.setTitle("A"), r -> r.setTitle("B")),
                variant(r -> r.setDescription("A"), r -> r.setDescription("B")),
                variant(r -> r.setPayload(json.createObjectNode().put("a", 1)),
                        r -> r.setPayload(json.createObjectNode().put("a", 2))));
    }

    @Test
    void siblingOrderRequestEqualityIncludesOrderAndVisibility() {
        check(SiblingOrderRequest::new,
                variant(r -> r.setParentId(1L), r -> r.setParentId(2L)),
                variant(r -> r.setOlderMemberId(1L), r -> r.setOlderMemberId(2L)),
                variant(r -> r.setYoungerMemberId(1L), r -> r.setYoungerMemberId(2L)),
                variant(r -> r.setSourceNote("A"), r -> r.setSourceNote("B")),
                variant(r -> r.setVisibility(GenealogyVisibility.RESTRICTED),
                        r -> r.setVisibility(GenealogyVisibility.MEMBERS_ONLY)));
    }

    @Test
    void privacyProcessRequestEqualityIncludesConfirmationAndExternalCopyDecision() {
        check(PrivacyProcessRequest::new,
                variant(r -> r.setExpectedVersion(1L), r -> r.setExpectedVersion(2L)),
                variant(r -> r.setExpectedMemberVersion(1L), r -> r.setExpectedMemberVersion(2L)),
                variant(r -> r.setExternalCopiesHandled(true), r -> r.setExternalCopiesHandled(false)),
                variant(r -> r.setConfirmation("REMOVE_DIRECT_IDENTIFIERS"), r -> r.setConfirmation("OTHER")));
    }

    @SafeVarargs
    private static <T> void check(Supplier<T> create, Variant<T>... fields) {
        T empty = create.get();
        assertThat(empty).isEqualTo(empty).isEqualTo(create.get());
        assertThat(empty).isNotEqualTo(null).isNotEqualTo(new Object());

        for (Variant<T> field : fields) {
            T first = create.get();
            T second = create.get();
            field.first.accept(first);
            assertThat(first).isNotEqualTo(second);
            assertThat(second).isNotEqualTo(first);

            field.first.accept(second);
            assertThat(first).isEqualTo(second);
            assertThat(first.hashCode()).isEqualTo(second.hashCode());

            field.second.accept(second);
            assertThat(first).isNotEqualTo(second);
            assertThat(second).isNotEqualTo(first);
        }
    }

    private static <T> Variant<T> variant(Consumer<T> first, Consumer<T> second) {
        return new Variant<>(first, second);
    }

    private record Variant<T>(Consumer<T> first, Consumer<T> second) {
    }
}
