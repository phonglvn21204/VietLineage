package com.company.project.module.event;

import com.company.project.common.service.mail.MailService;
import com.company.project.module.auth.service.TwilioVerifyClient;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.event.entity.Event;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.repository.EventRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.service.EvidenceFileStorage;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.location.entity.Location;
import com.company.project.module.location.enums.LocationVisibility;
import com.company.project.module.location.repository.LocationRepository;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

@SpringBootTest
@AutoConfigureMockMvc
public abstract class EventIntegrationFixture extends GenealogyTestFixture {
    protected static final LocalDateTime START = LocalDateTime.of(2026, 11, 15, 9, 0);
    protected static final String PRIVATE_MARKER = "SYNTHETIC-PRIVATE-EVENT";
    @Autowired protected EventRepository events;
    @Autowired protected LocationRepository locations;
    @Autowired protected EntityManager em;
    @Autowired protected PlatformTransactionManager transactions;
    @MockBean protected TwilioVerifyClient twilio;
    @MockBean protected MailService mail;
    @MockBean protected GoongMapsService goong;
    @MockBean protected StorageService storage;
    @MockBean protected EvidenceFileStorage files;
    protected User owner;
    protected User reader;
    protected Clan clan;
    protected FamilyTree tree;
    protected FamilyMember member;
    protected Location location;
    protected String base;

    @BeforeEach
    void eventFixture() {
        owner = newUser();
        reader = newUser();
        clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        tree = newTree(clan);
        member = newMember(tree, "Synthetic source");
        location = locations.saveAndFlush(Location.builder().clan(clan).name("Synthetic location")
                .visibility(LocationVisibility.MEMBERS_ONLY).build());
        base = "/api/v1/clans/" + clan.getId() + "/events";
    }

    @AfterEach
    void noExternalProviders() {
        verifyNoInteractions(twilio, mail, goong, storage, files);
    }

    protected Event event(EventStatus status, LocalDateTime start, LocalDateTime end,
            FamilyMember related, Location place) {
        return events.saveAndFlush(Event.builder().clan(clan).organizer(owner).financePlanRequired(false)
                .name(PRIVATE_MARKER).description(PRIVATE_MARKER + "-notes")
                .status(status).startTime(start).endTime(end).relatedMember(related).location(place).build());
    }

    protected Event event(EventStatus status) {
        return event(status, START, null, null, null);
    }

    protected String path(Event event) {
        return base + "/" + event.getId();
    }

    protected String treeBase() {
        return "/api/v1/family-trees/" + tree.getId();
    }

    protected String locationPath() {
        return "/api/v1/clans/" + clan.getId() + "/locations/" + location.getId();
    }

    protected JsonNode send(User caller, String method, String url, Object body, int status) throws Exception {
        HttpResult result = http(caller, method, url, body);
        assertThat(result.status()).as("HTTP %s %s", method, url).isEqualTo(status);
        if (status != 204) {
            assertThat(result.body().path("status").intValue()).isEqualTo(status);
        }
        return result.body();
    }

    protected HttpResult http(User caller, String method, String url, Object body) throws Exception {
        MockHttpServletRequestBuilder req = request(HttpMethod.valueOf(method), url)
                .header("Authorization", bearer(caller));
        if (body != null) {
            req.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        MvcResult result = mvc.perform(req).andReturn();
        String raw = result.getResponse().getContentAsString(StandardCharsets.UTF_8);
        JsonNode parsed = raw.isEmpty() ? json.nullNode() : json.readTree(raw);
        if (url.startsWith(base)) {
            assertThat(result.getResponse().getHeader("Cache-Control")).contains("no-store");
        }
        return new HttpResult(result.getResponse().getStatus(), parsed);
    }

    protected void error(User caller, String method, String url, Object body, int status, String code)
            throws Exception {
        JsonNode response = send(caller, method, url, body, status);
        assertThat(response.path("errorCode").asText()).isEqualTo(code);
        assertThat(response.has("data")).isFalse();
        assertThat(response.toString()).doesNotContain(PRIVATE_MARKER, "passwordHash", "email", "phone");
    }

    protected List<Long> ids(JsonNode response) {
        List<Long> ids = new ArrayList<>();
        response.at("/data/content").forEach(item -> ids.add(item.path("id").longValue()));
        return ids;
    }

    protected void tx(Runnable work) {
        new TransactionTemplate(transactions).executeWithoutResult(status -> work.run());
    }

    protected Map<String, Object> mergeBody(FamilyMember target) throws Exception {
        JsonNode p = send(owner, "GET", treeBase() + "/merge-preview?sourceMemberId=" + member.getId()
                + "&targetMemberId=" + target.getId(), null, 200);
        return Map.of("sourceMemberId", member.getId(), "targetMemberId", target.getId(),
                "expectedTreeVersion", p.at("/data/treeVersion").longValue(),
                "expectedSourceVersion", p.at("/data/source/version").longValue(),
                "expectedTargetVersion", p.at("/data/target/version").longValue());
    }

    protected String privacyBase() {
        return "/api/v1/family-trees/" + tree.getId() + "/privacy-requests";
    }

    protected JsonNode privacyRequest() throws Exception {
        return send(owner, "POST", privacyBase(), Map.of("memberId", member.getId(),
                "reason", "Synthetic test removal"), 201).path("data");
    }

    protected Map<String, Object> privacyBody(JsonNode request, boolean attest) {
        return Map.of("expectedVersion", request.path("version").longValue(),
                "expectedMemberVersion", request.path("memberVersion").longValue(),
                "externalCopiesHandled", attest, "confirmation", "REMOVE_DIRECT_IDENTIFIERS");
    }

    protected void hidden(Event event, User caller) throws Exception {
        error(caller, "GET", path(event), null, 404, "RESOURCE_NOT_FOUND");
        JsonNode list = send(caller, "GET", base, null, 200);
        assertThat(list.at("/data/totalElements").longValue()).isZero();
        assertThat(ids(list)).isEmpty();
        assertThat(list.toString()).doesNotContain(PRIVATE_MARKER);
    }

    protected record HttpResult(int status, JsonNode body) {
    }
}
