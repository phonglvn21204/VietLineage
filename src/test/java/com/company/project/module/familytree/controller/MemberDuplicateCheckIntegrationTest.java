package com.company.project.module.familytree.controller;

import com.company.project.module.familytree.GenealogyTestFixture;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.http.MediaType.APPLICATION_JSON;

@SpringBootTest
@AutoConfigureMockMvc
class MemberDuplicateCheckIntegrationTest extends GenealogyTestFixture {
    @Test
    void nameOnlyMatchesAreReturnedWithinTreeAndOutsidersAreDenied() throws Exception {
        var owner = newUser();
        var tree = newTree(newClan(owner));
        var person = newMember(tree, "Lê Văn An");
        newMember(newTree(newClan(owner)), "Lê Văn An");
        String path = "/api/v1/family-trees/" + tree.getId() + "/members/duplicate-check";
        mvc.perform(post(path).header("Authorization", bearer(owner)).contentType(APPLICATION_JSON)
                .content("{\"fullName\":\"  lê   văn an  \"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.total").value(1))
                .andExpect(jsonPath("$.data.candidates[0].memberId").value(person.getId()))
                .andExpect(jsonPath("$.data.candidates[0].exactName").value(true));
        mvc.perform(post(path).header("Authorization", bearer(owner)).contentType(APPLICATION_JSON)
                .content("{\"fullName\":\"Le Van An\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.candidates[0].exactName").value(false));
        mvc.perform(post(path).header("Authorization", bearer(newUser())).contentType(APPLICATION_JSON)
                .content("{\"fullName\":\"Lê Văn An\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(post(path).header("Authorization", bearer(owner)).contentType(APPLICATION_JSON)
                .content("{\"fullName\":\" \"}"))
                .andExpect(status().isBadRequest());
    }
}
