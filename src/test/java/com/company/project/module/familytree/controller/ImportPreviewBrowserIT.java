package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.ParentageKind;
import com.company.project.module.familytree.enums.ParentRole;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.fasterxml.jackson.databind.JsonNode;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.crypto.password.PasswordEncoder;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
    "spring.datasource.url=jdbc:h2:mem:import_preview_browser;MODE=PostgreSQL;DB_CLOSE_DELAY=-1",
    "spring.flyway.enabled=false", "spring.jpa.hibernate.ddl-auto=create-drop",
    "spring.h2.console.enabled=false", "server.address=127.0.0.1", "app.event-reminders.enabled=false"})
@AutoConfigureMockMvc
@EnabledIfSystemProperty(named = "import.browser", matches = "true")
class ImportPreviewBrowserIT extends GenealogyTestFixture {
    @Autowired TestRestTemplate http;
    @Autowired PasswordEncoder passwords;
    @Autowired FamilyRelationshipRepository relationships;
    @LocalServerPort int port;

    @Test
    void twoOwnersReviewMatchingTreeOverRealHttp() throws Exception {
        var sender = newUser();
        var receiver = newUser();
        String password = "Import-" + UUID.randomUUID() + "!7";
        for (var actor : List.of(sender, receiver)) {
            actor.setEmailVerified(true);
            actor.setPasswordHash(passwords.encode(password));
            users.saveAndFlush(actor);
        }
        var sourceClan = newClan(sender);
        var targetClan = newClan(receiver);
        membership(sender, sourceClan, MembershipStatus.ACTIVE);
        membership(receiver, targetClan, MembershipStatus.ACTIVE);
        var sourceTree = newTree(sourceClan);
        var targetTree = newTree(targetClan);
        var source = newMember(sourceTree, "Nguyễn Văn An");
        var target = newMember(targetTree, "Nguyễn Văn An");
        for (var person : List.of(source, target)) {
            person.setDateOfBirth(LocalDate.of(1970, 1, 1));
            members.saveAndFlush(person);
        }
        var child = newMember(sourceTree, "Nguyễn Văn Bình");
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(sourceTree).fromMember(source).toMember(child)
                .relationshipType(RelationshipType.PARENT_CHILD).status(RelationshipStatus.ACCEPTED)
                .parentageKind(ParentageKind.BIOLOGICAL).parentRole(ParentRole.FATHER)
                .canonicalKey("PARENT_CHILD:" + source.getId() + ":" + child.getId() + ":BIOLOGICAL").build());
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", bearer(sender));
        var created = http.exchange("/api/v1/genealogy-imports", HttpMethod.POST,
                new HttpEntity<>(Map.of("sourceTreeId", sourceTree.getId(), "targetClanId", targetClan.getId(),
                        "fields", List.of("fullName", "birthDate", "lifeStatus"), "evidenceIds", List.of(), "excludedMemberIds", List.of()), headers), JsonNode.class);
        assertThat(created.getStatusCode().value()).isEqualTo(201);
        long id = created.getBody().at("/data/id").asLong();
        Path frontend = Path.of(System.getProperty("import.fe-root")).toAbsolutePath();
        Path artifacts = Path.of("target", "import-preview-live").toAbsolutePath();
        Files.createDirectories(artifacts);
        Process browser = new ProcessBuilder("node", frontend.resolve("tests/support/import-preview-live.mjs").toString())
                .directory(frontend.toFile()).redirectErrorStream(true).redirectOutput(artifacts.resolve("browser.log").toFile()).start();
        try {
            browser.getOutputStream().write(json.writeValueAsBytes(Map.of("sender", sender.getEmail(), "receiver", receiver.getEmail(),
                    "password", password, "backend", "http://127.0.0.1:" + port, "artifacts", artifacts.toString(), "id", id,
                    "sourceTree", sourceTree.getName())));
            browser.getOutputStream().close();
            assertThat(browser.waitFor(150, TimeUnit.SECONDS)).isTrue();
            assertThat(browser.exitValue()).as(Files.readString(artifacts.resolve("browser.log"))).isZero();
        } finally {
            if (browser.isAlive()) {
                browser.descendants().forEach(ProcessHandle::destroyForcibly);
                browser.destroyForcibly();
            }
        }
        assertThat(members.findById(source.getId()).orElseThrow().isArchived()).isTrue();
        assertThat(members.findById(child.getId()).orElseThrow().getImportedToTreeId()).isEqualTo(targetTree.getId());
    }
}
