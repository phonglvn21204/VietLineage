package com.company.project.module.familytree.controller;

import com.company.project.module.familytree.FamilyMemberVersionTestFixture;
import org.junit.jupiter.api.Test;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class FamilyMemberVersionIntegrationTest extends FamilyMemberVersionTestFixture {
    @Test
    void aliasReplacementAdvancesVersionEvenWhenTimestampDoesNotChange() throws Exception {
        try (var ignored = fixedClock()) {
            accepted("{\"expectedVersion\":0,\"names\":[{\"value\":\"Alias\"}]}", 1);
            committed(1, List.of("Alias"));
            accepted("{\"expectedVersion\":1,\"names\":[{\"value\":\"Alias\"}]}", 2);
            committed(2, List.of("Alias"));
            auditVersions(1, 2);
            LocalDateTime updatedAt = members.findById(member.getId()).orElseThrow().getUpdatedAt();
            assertThat(updatedAt).isEqualTo(FIXED_TIME);
        }
    }

    @Test
    void clearingAliasesAdvancesVersionOnce() throws Exception {
        try (var ignored = fixedClock()) {
            accepted("{\"expectedVersion\":0,\"names\":[{\"value\":\"Alias\"}]}", 1);
            accepted("{\"expectedVersion\":1,\"names\":[]}", 2);
            committed(2, List.of());
            auditVersions(1, 2);
        }
    }

    @Test
    void acceptedSameValueProfileEditStillConsumesOneVersion() throws Exception {
        try (var ignored = fixedClock()) {
            accepted("{\"expectedVersion\":0,\"fullName\":\"Synthetic profile\"}", 1);
            committed(1, List.of());
            auditVersions(1);
        }
    }

    @Test
    void dirtyProfileAndAliasesDoNotDoubleIncrement() throws Exception {
        try (var ignored = fixedClock()) {
            accepted("{\"expectedVersion\":0,\"fullName\":\"Synthetic edited profile\","
                    + "\"names\":[{\"value\":\"Alias\"}]}", 1);
            committed(1, List.of("Alias"));
            assertThat(members.findById(member.getId()).orElseThrow().getFullName())
                    .isEqualTo("Synthetic edited profile");
            auditVersions(1);
        }
    }

    @Test
    void staleAliasRequestCannotOverwriteCommittedAliases() throws Exception {
        try (var ignored = fixedClock()) {
            accepted("{\"expectedVersion\":0,\"names\":[{\"value\":\"Winner\"}]}", 1);
            HttpResult response = patchProfile("{\"expectedVersion\":0,\"names\":[{\"value\":\"Stale\"}]}");
            assertThat(response.status()).isEqualTo(409);
            assertThat(response.body().path("errorCode").textValue()).isEqualTo("VERSION_CONFLICT");
            assertThat(response.body().has("data")).isFalse();
            committed(1, List.of("Winner"));
            auditVersions(1);
        }
    }

    @Test
    void rejectedDuplicateAliasesDoNotChangeProfileVersionOrAudit() throws Exception {
        try (var ignored = fixedClock()) {
            HttpResult response = patchProfile("{\"expectedVersion\":0,\"names\":["
                    + "{\"value\":\"Alias\"},{\"value\":\"Alias\"}]}");
            assertThat(response.status()).isEqualTo(400);
            assertThat(response.body().has("data")).isFalse();
            committed(0, List.of());
            auditVersions();
        }
    }

    @Test
    void aliasVersionAndAuditRollBackTogether() throws Exception {
        try (var ignored = fixedClock()) {
            new TransactionTemplate(transactions).executeWithoutResult(status -> {
                try {
                    accepted("{\"expectedVersion\":0,\"names\":[{\"value\":\"Rollback\"}]}", 1);
                } catch (Exception exception) {
                    throw new IllegalStateException("Synthetic rollback request failed", exception);
                }
                status.setRollbackOnly();
            });
            committed(0, List.of());
            auditVersions();
        }
    }
}
