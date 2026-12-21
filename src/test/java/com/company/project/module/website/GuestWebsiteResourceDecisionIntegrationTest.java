package com.company.project.module.website;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.enums.RelationshipType;
import com.company.project.module.familytree.repository.FamilyRelationshipRepository;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.dto.response.PrivateMediaFileResponse;
import com.company.project.module.website.entity.ClanWebsite;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** HTTP/H2 projections and committed state; file signing remains a mock, not a live storage test. */
class GuestWebsiteResourceDecisionIntegrationTest extends WebsiteSharingFixture {
    @Autowired private MediaAlbumRepository albums;
    @Autowired private MediaAssetRepository assets;
    @Autowired private MemberNameRepository names;
    @Autowired private FamilyRelationshipRepository relationships;
    @Autowired private JdbcTemplate jdbc;
    private long websiteId;

    @Test
    void guestMemberLinkOpensSharedProfileAndStopsAfterTreeIsUnselected() throws Exception {
        select(List.of(tree.getId()), List.of());
        String path = guestCall("GET", "/trees/" + tree.getId() + "/members/" + member.getId(),
                null, null, 200).at("/data/sharePath").asText();
        assertThat(path).matches("/shared/profiles/[A-Za-z0-9_-]{43}");
        mvc.perform(get("/api/v1/public/profiles/" + path.substring(path.lastIndexOf('/') + 1)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.fields.fullName").value(member.getFullName()));
        select(List.of(), List.of());
        mvc.perform(get("/api/v1/public/profiles/" + path.substring(path.lastIndexOf('/') + 1)))
                .andExpect(status().isNotFound());
    }

    @BeforeEach
    void publicWebsite() throws Exception {
        websiteId = site("PUBLIC").path("id").asLong();
    }

    @AfterEach
    void verifiedStorageCallsStayLocalToThisTest() {
        clearInvocations(storage);
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "pending", "removed", "merged"})
    void everyPrivacyOrLifecycleFlagHidesProfileAndIncidentEdgesFromGuest(String flag) throws Exception {
        FamilyMember survivor = newMember(tree, "Visible survivor");
        relationships.saveAndFlush(FamilyRelationship.builder().familyTree(tree).fromMember(member).toMember(survivor)
                .relationshipType(RelationshipType.SIBLING).status(RelationshipStatus.ACCEPTED)
                .visibility(GenealogyVisibility.MEMBERS_ONLY)
                .canonicalKey("SIBLING:" + member.getId() + ":" + survivor.getId()).build());
        select(List.of(tree.getId()), List.of());
        tx(() -> {
            FamilyMember current = em.find(FamilyMember.class, member.getId());
            switch (flag) {
                case "archived" -> current.setArchived(true);
                case "pending" -> current.setErasurePending(true);
                case "removed" -> current.setDirectIdentifiersRemoved(true);
                case "merged" -> current.setMergedInto(em.find(FamilyMember.class, survivor.getId()));
                default -> throw new IllegalArgumentException(flag);
            }
        });
        var before = protectedState();

        JsonNode graph = guestCall("GET", "/trees/" + tree.getId() + "/graph", null, null, 200).path("data");
        assertThat(nodeIds(graph.path("nodes"))).containsExactly(survivor.getId());
        assertThat(graph.path("edges")).isEmpty();
        assertThat(graph.path("completeness").asText()).isEqualTo("SCOPE_COMPLETE");
        guestNotFound("/trees/" + tree.getId() + "/members/" + member.getId());
        assertThat(protectedState()).isEqualTo(before);
        verifyNoInteractions(storage);
    }

    @Test
    void guestMemberShowsOnlySharedAliasesAndDoesNotExposeAccountOrPrivateSources() throws Exception {
        names.saveAndFlush(MemberName.builder().member(member).value("Shared family alias")
                .normalizedValue("shared family alias").visibility(GenealogyVisibility.MEMBERS_ONLY)
                .sourceNote("PRIVATE-ALIAS-SOURCE").build());
        names.saveAndFlush(MemberName.builder().member(member).value("PRIVATE-ALIAS")
                .normalizedValue("private alias").visibility(GenealogyVisibility.RESTRICTED).build());
        tx(() -> {
            FamilyMember current = em.find(FamilyMember.class, member.getId());
            current.setBiography("Reviewed family biography");
            current.setHometown("Reviewed hometown");
        });
        select(List.of(tree.getId()), List.of());
        var before = protectedState();

        JsonNode detail = guestCall("GET", "/trees/" + tree.getId() + "/members/" + member.getId(), null, null, 200).path("data");
        assertThat(detail.path("id").asLong()).isEqualTo(member.getId());
        assertThat(detail.path("fullName").asText()).isEqualTo(member.getFullName());
        assertThat(detail.path("biography").asText()).isEqualTo("Reviewed family biography");
        assertThat(detail.path("hometown").asText()).isEqualTo("Reviewed hometown");
        assertThat(detail.path("otherNames")).hasSize(1);
        assertThat(detail.at("/otherNames/0").asText()).isEqualTo("Shared family alias");
        assertThat(detail.toString()).doesNotContain("PRIVATE-ALIAS", "sourceNote", "userId", "email", "phone");
        assertThat(protectedState()).isEqualTo(before);
    }

    @Test
    void completedPrivacyProcessingRemovesPreviouslyVisibleGuestProfileAndAliases() throws Exception {
        names.saveAndFlush(MemberName.builder().member(member).value("Shared before erasure")
                .normalizedValue("shared before erasure").visibility(GenealogyVisibility.MEMBERS_ONLY).build());
        select(List.of(tree.getId()), List.of());
        assertThat(guestCall("GET", "/trees/" + tree.getId() + "/members/" + member.getId(), null, null, 200)
                .at("/data/otherNames/0").asText()).isEqualTo("Shared before erasure");

        JsonNode request = privacyRequest();
        JsonNode completed = send(owner, "POST", privacyBase() + "/" + request.path("id").asLong() + "/process",
                privacyBody(request, true), 200).path("data");
        assertThat(completed.path("status").asText()).isEqualTo("COMPLETED");
        assertThat(members.findById(member.getId()).orElseThrow().isDirectIdentifiersRemoved()).isTrue();
        assertThat(names.findByMemberId(member.getId())).isEmpty();
        var afterCompletion = protectedState();

        guestNotFound("/trees/" + tree.getId() + "/members/" + member.getId());
        JsonNode graph = guestCall("GET", "/trees/" + tree.getId() + "/graph", null, null, 200).path("data");
        assertThat(graph.path("nodes")).isEmpty();
        assertThat(graph.path("edges")).isEmpty();
        assertThat(graph.toString()).doesNotContain(member.getFullName(), "Shared before erasure");
        assertThat(protectedState()).isEqualTo(afterCompletion);
    }

    @ParameterizedTest
    @ValueSource(strings = {"missing", "other-tree"})
    void memberDetailCannotEscapeTheExplicitlySelectedTree(String target) throws Exception {
        FamilyTree other = newTree(clan);
        FamilyMember otherMember = newMember(other, "Unselected other-tree member");
        select(List.of(tree.getId()), List.of());
        long requestedId = target.equals("missing") ? Long.MAX_VALUE : otherMember.getId();
        var before = protectedState();
        guestNotFound("/trees/" + tree.getId() + "/members/" + requestedId);
        assertThat(protectedState()).isEqualTo(before);
    }

    @ParameterizedTest
    @CsvSource({"tree,missing", "tree,foreign", "album,missing", "album,foreign"})
    void retainedSelectionCannotGrantDeletedOrForeignResources(String kind, String condition) throws Exception {
        Clan foreign = newClan(owner);
        FamilyTree foreignTree = newTree(foreign);
        MediaAlbum foreignAlbum = albums.saveAndFlush(MediaAlbum.builder().clan(foreign).name("Foreign private album").build());
        long selectedId = condition.equals("missing") ? Long.MAX_VALUE
                : kind.equals("tree") ? foreignTree.getId() : foreignAlbum.getId();
        String field = kind.equals("tree") ? "guestTreeIds" : "guestAlbumIds";
        tx(() -> em.find(ClanWebsite.class, websiteId).setSelectionJson("{\"" + field + "\":[" + selectedId + "]}"));
        var before = protectedState();

        JsonNode listed = guestCall("GET", kind.equals("tree") ? "/trees" : "/albums", null, null, 200).path("data");
        assertThat(listed).isEmpty();
        guestNotFound(kind.equals("tree") ? "/trees/" + selectedId + "/graph" : "/albums/" + selectedId);
        assertThat(protectedState()).isEqualTo(before);
        verifyNoInteractions(storage);
    }

    @ParameterizedTest
    @CsvSource({"true,true", "true,false", "false,true", "false,false"})
    void albumImageUsesUploaderBoundSigningAndNeverReturnsAnUnsignedFileUrl(boolean hasUploader, boolean signed) throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Selected album").build());
        MediaAsset image = asset(album, "Only selected image", MediaType.IMAGE);
        if (!hasUploader) {
            image.setUploader(null);
            assets.saveAndFlush(image);
        }
        Long uploaderId = hasUploader ? owner.getId() : null;
        when(storage.mediaAssetDownload(image.getFileUrl(), uploaderId))
                .thenReturn(signed ? signature("https://signed.invalid/selected-image") : null);
        select(List.of(), List.of(album.getId()));
        var before = protectedState();

        JsonNode result = guestCall("GET", "/albums/" + album.getId(), null, null, 200).path("data");
        assertThat(result.path("id").asLong()).isEqualTo(album.getId());
        assertThat(result.at("/images/totalElements").asLong()).isEqualTo(1);
        JsonNode projected = result.at("/images/content/0");
        assertThat(projected.path("id").asLong()).isEqualTo(image.getId());
        assertThat(projected.path("caption").asText()).isEqualTo("Only selected image");
        if (signed) {
            assertThat(projected.path("url").asText()).isEqualTo("https://signed.invalid/selected-image");
        } else {
            assertThat(projected.hasNonNull("url")).isFalse();
        }
        assertThat(result.toString()).doesNotContain(image.getFileUrl(), "uploaderId", "fileUrl", "thumbnailUrl");
        verify(storage).mediaAssetDownload(image.getFileUrl(), uploaderId);
        assertThat(protectedState()).isEqualTo(before);
    }

    @Test
    void albumPagingCountsOnlyImagesAndDoesNotSignVideoOrDocumentAssets() throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Image paging album").build());
        List<Long> expectedImages = new ArrayList<>();
        for (int i = 0; i < 25; i++) {
            expectedImages.add(asset(album, "Image " + i, MediaType.IMAGE).getId());
        }
        asset(album, "Private video", MediaType.VIDEO);
        asset(album, "Private document", MediaType.DOCUMENT);
        when(storage.mediaAssetDownload(anyString(), eq(owner.getId())))
                .thenReturn(signature("https://signed.invalid/image-only"));
        select(List.of(), List.of(album.getId()));
        var before = protectedState();

        JsonNode first = guestCall("GET", "/albums/" + album.getId(), null, null, 200).at("/data/images");
        JsonNode second = guestCall("GET", "/albums/" + album.getId() + "?page=1", null, null, 200).at("/data/images");
        JsonNode lastAllowed = guestCall("GET", "/albums/" + album.getId() + "?page=10000", null, null, 200).at("/data/images");
        assertThat(first.path("content")).hasSize(24);
        assertThat(second.path("content")).hasSize(1);
        assertThat(first.path("totalElements").asLong()).isEqualTo(25);
        assertThat(second.path("totalElements").asLong()).isEqualTo(25);
        assertThat(first.path("totalPages").asInt()).isEqualTo(2);
        assertThat(lastAllowed.path("pageNumber").asInt()).isEqualTo(10000);
        assertThat(lastAllowed.path("content")).isEmpty();
        List<Long> firstIds = nodeIds(first.path("content"));
        List<Long> secondIds = nodeIds(second.path("content"));
        assertThat(firstIds).doesNotContainAnyElementsOf(secondIds);
        Set<Long> actual = new HashSet<>(firstIds);
        actual.addAll(secondIds);
        assertThat(actual).containsExactlyInAnyOrderElementsOf(expectedImages);
        assertThat(first.toString() + second).doesNotContain("Private video", "Private document", "fileUrl", "uploaderId");
        verify(storage, times(25)).mediaAssetDownload(anyString(), eq(owner.getId()));
        assertThat(protectedState()).isEqualTo(before);
    }

    private void select(List<Long> selectedTrees, List<Long> selectedAlbums) throws Exception {
        long version = websites.findById(websiteId).orElseThrow().getVersion();
        send(owner, "PUT", web() + "/selection", Map.of("version", version,
                "treeIds", selectedTrees, "eventIds", List.of(), "albumIds", selectedAlbums,
                "guestTreeIds", selectedTrees, "guestAlbumIds", selectedAlbums), 200);
    }

    private MediaAsset asset(MediaAlbum album, String caption, MediaType type) {
        return assets.saveAndFlush(MediaAsset.builder().album(album).uploader(owner).caption(caption).mediaType(type)
                .fileUrl("https://private-source.invalid/media/" + owner.getId() + "/" + caption.replace(' ', '-') + ".png")
                .mimeType(type == MediaType.IMAGE ? "image/png" : type == MediaType.VIDEO ? "video/mp4" : "application/pdf")
                .fileSize(500L).build());
    }

    private PrivateMediaFileResponse signature(String url) {
        return new PrivateMediaFileResponse(url, "GET", Instant.parse("2026-12-13T12:00:00Z"), Map.of());
    }

    private void guestNotFound(String suffix) throws Exception {
        assertThat(guestCall("GET", suffix, null, null, 404).path("errorCode").asText()).isEqualTo("RESOURCE_NOT_FOUND");
    }

    private List<Long> nodeIds(JsonNode rows) {
        List<Long> ids = new ArrayList<>();
        rows.forEach(row -> ids.add(row.path("id").asLong()));
        return ids;
    }

    private Map<String, List<Map<String, Object>>> protectedState() {
        Map<String, List<Map<String, Object>>> state = new LinkedHashMap<>();
        state.put("website", jdbc.queryForList("select * from clan_websites where id=?", websiteId));
        state.put("trees", jdbc.queryForList("select * from family_trees where clan_id=? order by id", clan.getId()));
        state.put("members", jdbc.queryForList("select * from family_members where family_tree_id in "
                + "(select id from family_trees where clan_id=?) order by id", clan.getId()));
        state.put("names", jdbc.queryForList("select * from member_names where member_id in "
                + "(select id from family_members where family_tree_id in (select id from family_trees where clan_id=?)) order by id", clan.getId()));
        state.put("relationships", jdbc.queryForList("select * from family_relationships where family_tree_id in "
                + "(select id from family_trees where clan_id=?) order by id", clan.getId()));
        state.put("albums", jdbc.queryForList("select * from media_albums where clan_id=? order by id", clan.getId()));
        state.put("assets", jdbc.queryForList("select * from media_assets where album_id in "
                + "(select id from media_albums where clan_id=?) order by id", clan.getId()));
        state.put("histories", jdbc.queryForList("select * from modification_histories where family_tree_id in "
                + "(select id from family_trees where clan_id=?) order by id", clan.getId()));
        return state;
    }
}
