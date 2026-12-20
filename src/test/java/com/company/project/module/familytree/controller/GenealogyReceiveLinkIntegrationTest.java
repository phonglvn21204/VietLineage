package com.company.project.module.familytree.controller;

import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

@SpringBootTest
@AutoConfigureMockMvc
class GenealogyReceiveLinkIntegrationTest extends GenealogyTestFixture {
    @Test
    void linkResolvesOnlyForSourceOwnerAndInvalidatesWhenRecipientOwnerChanges() throws Exception {
        var owner = newUser();
        var sender = newUser();
        var target = newClan(owner);
        var source = newClan(sender);
        String root = "/api/v1/genealogy-imports/receive-links";
        send(sender, root, Map.of("clanId", target.getId()), 403);
        String token = send(owner, root, Map.of("clanId", target.getId()), 200).path("token").asText();
        var body = Map.of("sourceClanId", source.getId(), "token", token);
        var resolved = send(sender, root + "/resolve", body, 200);
        assertThat(resolved.path("clanId").asLong()).isEqualTo(target.getId());
        assertThat(resolved.path("name").asText()).isEqualTo(target.getName());
        assertThat(resolved.has("ownerId")).isFalse();
        send(owner, root + "/resolve", body, 403);
        send(sender, root + "/resolve", Map.of("sourceClanId", source.getId(), "token", token + "x"), 400);
        var sameClan = mvc.perform(post(root + "/resolve").header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsBytes(Map.of("sourceClanId", target.getId(), "token", token))))
                .andReturn().getResponse();
        assertThat(sameClan.getStatus()).isEqualTo(400);
        assertThat(json.readTree(sameClan.getContentAsString()).path("errorCode").asText())
                .isEqualTo("RECEIVE_CODE_SAME_CLAN");
        target.setOwnershipVersion(target.getOwnershipVersion() + 1);
        clans.saveAndFlush(target);
        send(sender, root + "/resolve", body, 400);
    }

    private JsonNode send(User user, String path, Object body, int expected) throws Exception {
        var response = mvc.perform(post(path).header("Authorization", bearer(user))
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsBytes(body)))
                .andReturn().getResponse();
        assertThat(response.getStatus()).isEqualTo(expected);
        return json.readTree(response.getContentAsByteArray()).path("data");
    }
}
