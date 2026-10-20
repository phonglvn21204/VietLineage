package com.company.project.module.familytree;

import com.company.project.module.event.EventIntegrationFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.repository.DuplicateSuggestionRepository;
import com.company.project.module.familytree.support.GenealogyAudit;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.autoconfigure.web.servlet.MockMvcPrint;
import org.springframework.boot.test.mock.mockito.SpyBean;
import org.springframework.jdbc.core.JdbcTemplate;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;

@AutoConfigureMockMvc(print = MockMvcPrint.NONE)
public abstract class DuplicateReviewFixture extends EventIntegrationFixture {
    @Autowired protected JdbcTemplate jdbc;
    @Autowired protected DuplicateSuggestionRepository reviews;
    @SpyBean protected GenealogyAudit audit;
    protected FamilyMember candidate;
    protected String reviewBase;

    @BeforeEach
    void duplicateFixture() {
        member.setDateOfBirth(LocalDate.of(1980, 5, 12));
        member = members.saveAndFlush(member);
        candidate = newMember(tree, member.getFullName());
        candidate.setDateOfBirth(member.getDateOfBirth());
        candidate = members.saveAndFlush(candidate);
        reviewBase = treeBase() + "/duplicate-reviews";
    }

    protected JsonNode preview() throws Exception {
        return preview(member.getId(), candidate.getId());
    }

    protected JsonNode preview(Long a, Long b) throws Exception {
        return send(owner, "GET", reviewBase + "/preview?memberAId=" + a + "&memberBId=" + b, null, 200).path("data");
    }

    protected Map<String, Object> command(JsonNode p, String action) {
        var body = new LinkedHashMap<String, Object>();
        body.put("memberAId", p.path("memberAId").asLong());
        body.put("memberBId", p.path("memberBId").asLong());
        body.put("action", action);
        body.put("expectedTreeVersion", p.path("treeVersion").asLong());
        body.put("expectedAVersion", p.path("aVersion").asLong());
        body.put("expectedBVersion", p.path("bVersion").asLong());
        body.put("expectedReviewVersion", p.path("review").isObject() ? p.at("/review/version").asLong() : -1);
        body.put("detectionMethod", p.path("detectionMethod").asText());
        body.put("snapshotKey", p.path("snapshotKey").asText());
        return body;
    }

    protected JsonNode decide(String action, int status) throws Exception {
        return send(owner, "POST", reviewBase, command(preview(), action), status).path("data");
    }

    protected long reviewCount() {
        return jdbc.queryForObject("select count(*) from duplicate_suggestions where family_tree_id=?",
                Long.class, tree.getId());
    }

    protected long auditCount() {
        return jdbc.queryForObject("select count(*) from modification_histories where family_tree_id=? "
                + "and entity_type='DUPLICATE_REVIEW'", Long.class, tree.getId());
    }

    protected JsonNode candidates(Long source, int limit) throws Exception {
        return send(owner, "GET", treeBase() + "/members/" + source + "/duplicate-candidates?limit=" + limit,
                null, 200).path("data");
    }

    protected Map<String, Object> patchBody(String field, Object value) {
        return Map.of("expectedVersion", members.findById(member.getId()).orElseThrow().getVersion(), field, value);
    }
}

