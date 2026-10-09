package com.company.project.module.familytree.controller;

import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.dto.response.EvidenceFileResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.SourceEvidence;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.SourceEvidenceRepository;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.user.entity.User;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@SpringBootTest
@AutoConfigureMockMvc
class SourceEvidenceSecurityIntegrationTest extends GenealogyTestFixture {
    @MockBean EvidenceFileStorage files;
    @Autowired SourceEvidenceRepository sources;
    User owner, reader;
    FamilyTree tree;
    FamilyMember m;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        m = newMember(tree, "Person");
    }

    @Test
    void privateEvidenceHiddenFromListCountAndDetail() throws Exception {
        long id = create("RESTRICTED");
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(route() + "/" + id).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(get(route() + "/" + id).header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.providedById").value(owner.getId()));
    }

    @Test
    void publicMetadataDoesNotExposeFileOrProviderAccount() throws Exception {
        long id = create("MEMBERS_ONLY");
        mvc.perform(get(route() + "/" + id).header("Authorization", bearer(reader)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.providedById").doesNotExist())
                .andExpect(jsonPath("$.data.fileUrl").doesNotExist())
                .andExpect(jsonPath("$.data.privateObjectKey").doesNotExist());
    }

    @Test
    void hiddenMemberHidesOtherwiseSharedEvidence() throws Exception {
        long id = create("MEMBERS_ONLY");
        m.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(m);
        mvc.perform(get(route()).header("Authorization", bearer(reader)))
                .andExpect(jsonPath("$.data.totalElements").value(0));
        mvc.perform(get(route() + "/" + id).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
    }

    @Test
    void fileUploadVerifyAndDownloadRecheckAcl() throws Exception {
        long id = create("MEMBERS_ONLY");
        when(files.upload(anyString(), eq("application/pdf"), eq(100L)))
                .thenReturn(
                        new EvidenceFileResponse(
                                "https://private.invalid/signed-put",
                                "PUT",
                                Instant.now().plusSeconds(300),
                                Map.of(),
                                null));
        when(files.verify(anyString(), eq("application/pdf"), eq(100L)))
                .thenAnswer(call -> "evidence/" + id + "/" + UUID.randomUUID() + ".pdf");
        when(files.download(anyString()))
                .thenReturn(
                        new EvidenceFileResponse(
                                "https://private.invalid/signed-get",
                                "GET",
                                Instant.now().plusSeconds(60),
                                Map.of(),
                                null));
        mvc.perform(
                        post(route() + "/" + id + "/upload-url")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(
                                        "{\"expectedVersion\":0,\"contentType\":\"application/pdf\",\"fileSize\":100}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.evidenceVersion").value(1))
                .andExpect(jsonPath("$.data.publicUrl").doesNotExist());
        mvc.perform(
                        get(route() + "/" + id + "/download-url")
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isConflict());
        mvc.perform(
                        post(route() + "/" + id + "/verify-file")
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content("{\"expectedVersion\":1}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fileState").value("VERIFIED"));
        mvc.perform(
                        get(route() + "/" + id + "/download-url")
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isOk());
        m.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(m);
        mvc.perform(
                        get(route() + "/" + id + "/download-url")
                                .header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        verify(files, times(1)).download(anyString());
    }

    @Test
    void legacyPublicUrlIsQuarantined() throws Exception {
        var source =
                sources.saveAndFlush(
                        SourceEvidence.builder()
                                .familyMember(m)
                                .title("Legacy")
                                .sourceType("FILE")
                                .fileUrl("https://public.invalid/private-paper.pdf")
                                .build());
        mvc.perform(get(route() + "/" + source.getId()).header("Authorization", bearer(owner)))
                .andExpect(jsonPath("$.data.fileState").value("LEGACY_UNVERIFIED"))
                .andExpect(jsonPath("$.data.fileUrl").doesNotExist());
        mvc.perform(
                        get(route() + "/" + source.getId() + "/download-url")
                                .header("Authorization", bearer(owner)))
                .andExpect(status().isConflict());
        verifyNoInteractions(files);
    }

    @Test
    void writeVersionAndAttachmentScopeProtected() throws Exception {
        var body = body("MEMBERS_ONLY");
        mvc.perform(
                        post(route())
                                .header("Authorization", bearer(reader))
                                .contentType("application/json")
                                .content(json.writeValueAsString(body)))
                .andExpect(status().isForbidden());
        body.put("relationshipIds", List.of(999999999L));
        mvc.perform(
                        post(route())
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(json.writeValueAsString(body)))
                .andExpect(status().isNotFound());
        long id = create("MEMBERS_ONLY");
        body = body("MEMBERS_ONLY");
        body.put("expectedVersion", 99);
        mvc.perform(
                        put(route() + "/" + id)
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(json.writeValueAsString(body)))
                .andExpect(status().isConflict());
    }

    @Test
    void callerCannotAttachArbitraryObjectKeyOrUnsafeUrl() throws Exception {
        var body = body("MEMBERS_ONLY");
        body.put("privateObjectKey", "someone-else/key");
        mvc.perform(
                        post(route())
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest());
        body.remove("privateObjectKey");
        body.put("sourceUrl", "file:///etc/passwd");
        mvc.perform(
                        post(route())
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest());
        body.put("sourceUrl", "relative/private-document");
        mvc.perform(
                        post(route())
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(json.writeValueAsString(body)))
                .andExpect(status().isBadRequest());
        body.put("sourceUrl", "HTTPS://example.test/document");
        mvc.perform(
                        post(route())
                                .header("Authorization", bearer(owner))
                                .contentType("application/json")
                                .content(json.writeValueAsString(body)))
                .andExpect(status().isCreated());
    }

    private Map<String, Object> body(String visibility) {
        var map = new LinkedHashMap<String, Object>();
        map.put("memberId", m.getId());
        map.put("title", "Sổ gia đình");
        map.put("sourceType", "DOCUMENT");
        map.put("visibility", visibility);
        return map;
    }

    private long create(String visibility) throws Exception {
        return json.readTree(
                        mvc.perform(
                                        post(route())
                                                .header("Authorization", bearer(owner))
                                                .contentType("application/json")
                                                .content(json.writeValueAsString(body(visibility))))
                                .andExpect(status().isCreated())
                                .andReturn()
                                .getResponse()
                                .getContentAsString())
                .at("/data/id")
                .asLong();
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/evidence";
    }
}
