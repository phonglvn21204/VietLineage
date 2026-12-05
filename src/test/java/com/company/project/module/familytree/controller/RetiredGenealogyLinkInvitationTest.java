package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@SpringBootTest
class RetiredGenealogyLinkInvitationTest {
    @Autowired
    @Qualifier("requestMappingHandlerMapping")
    private RequestMappingHandlerMapping mappings;

    @Test
    void legacyCrossClanRoutesAreRemovedWhileSupportedInvitationsRemain() {
        var paths = mappings.getHandlerMethods().keySet().stream()
                .flatMap(mapping -> mapping.getPatternValues().stream())
                .toList();

        assertThat(paths).noneMatch(path -> path.contains("genealogy-link-invitations"));
        assertThat(paths).noneMatch(path -> path.contains("genealogy-link-requests"));
        assertThat(paths).contains(
                "/api/v1/invitations",
                "/api/v1/invitations/code/{code}/accept",
                "/api/v1/clans/{clanId}/tree-navigation-links/invitations",
                "/api/v1/clans/{clanId}/tree-navigation-links/invitations/accept");
    }
}
