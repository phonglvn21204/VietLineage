package com.company.project.module.familytree;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.mockito.MockedStatic;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;

@SpringBootTest
@AutoConfigureMockMvc
public abstract class FamilyMemberVersionTestFixture extends GenealogyTestFixture {
    protected static final LocalDateTime FIXED_TIME = LocalDateTime.of(2026, 10, 13, 12, 0, 0, 123456000);
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected PlatformTransactionManager transactions;
    @MockBean private TwilioVerifyClient twilio;
    @MockBean private MailService mail;
    @MockBean private GoongMapsService goong;
    @MockBean private StorageService storage;
    @MockBean private EvidenceFileStorage files;
    protected User owner;
    protected FamilyTree tree;
    protected FamilyMember member;

    @BeforeEach
    void createSyntheticProfile() {
        try (MockedStatic<LocalDateTime> ignored = fixedClock()) {
            owner = newUser();
            tree = newTree(newClan(owner));
            member = newMember(tree, "Synthetic profile");
        }
        assertThat(members.findById(member.getId()).orElseThrow().getUpdatedAt()).isEqualTo(FIXED_TIME);
    }

    @AfterEach
    void noProviderCalls() {
        verifyNoInteractions(twilio, mail, goong, storage, files);
    }

    protected MockedStatic<LocalDateTime> fixedClock() {
        MockedStatic<LocalDateTime> clock = mockStatic(LocalDateTime.class, CALLS_REAL_METHODS);
        clock.when(LocalDateTime::now).thenReturn(FIXED_TIME);
        return clock;
    }

    protected HttpResult patchProfile(String body) throws Exception {
        var result = mvc.perform(patch("/api/v1/family-members/{id}", member.getId())
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON).content(body))
                .andReturn();
        return new HttpResult(result.getResponse().getStatus(),
                json.readTree(result.getResponse().getContentAsByteArray()));
    }

    protected JsonNode accepted(String body, long version) throws Exception {
        HttpResult response = patchProfile(body);
        assertThat(response.status()).isEqualTo(200);
        assertThat(response.body().path("status").intValue()).isEqualTo(200);
        assertThat(response.body().at("/data/version").longValue()).isEqualTo(version);
        return response.body().path("data");
    }

    protected void committed(long version, List<String> aliases) {
        assertThat(members.findById(member.getId()).orElseThrow().getVersion()).isEqualTo(version);
        assertThat(jdbc.queryForList("select name_value from member_names where member_id = ? order by name_value",
                String.class, member.getId())).containsExactlyElementsOf(aliases);
    }

    protected void auditVersions(long... versions) throws Exception {
        List<String> before = jdbc.queryForList("select old_value from modification_histories "
                + "where family_tree_id = ? and entity_type = 'MEMBER' and entity_id = ? order by id",
                String.class, tree.getId(), member.getId());
        List<String> after = jdbc.queryForList("select new_value from modification_histories "
                + "where family_tree_id = ? and entity_type = 'MEMBER' and entity_id = ? order by id",
                String.class, tree.getId(), member.getId());
        assertThat(before).hasSize(versions.length);
        assertThat(after).hasSize(versions.length);
        for (int i = 0; i < versions.length; i++) {
            assertThat(json.readTree(before.get(i)).path("version").longValue()).isEqualTo(versions[i] - 1);
            assertThat(json.readTree(after.get(i)).path("version").longValue()).isEqualTo(versions[i]);
        }
    }

    protected record HttpResult(int status, JsonNode body) {
    }
}
