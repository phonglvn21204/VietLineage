package com.company.project.module.media;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyBranch;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.BranchStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.repository.FamilyBranchRepository;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import com.fasterxml.jackson.databind.JsonNode;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MediaScopeIntegrationTest extends GenealogyTestFixture {
    @Autowired private MediaAlbumRepository albums;
    @Autowired private MediaAssetRepository assets;
    @Autowired private FamilyBranchRepository branches;

    @Test
    void archivedProfileMediaCannotBeReadThroughMemberOrAssetEndpoints() throws Exception {
        User owner = newUser();
        User reader = newUser();
        Clan clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        FamilyMember person = newMember(newTree(clan), "Private fixture");
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Fixture album").build());
        MediaAsset asset = assets.saveAndFlush(MediaAsset.builder().album(album).uploader(reader)
                .mediaType(MediaType.IMAGE).fileUrl("https://example.test/private.jpg").build());
        person.setMediaAssets(new ArrayList<>(List.of(asset)));
        person.setArchived(true);
        members.saveAndFlush(person);
        String base = "/api/v1/clans/" + clan.getId();
        mvc.perform(get(base + "/members/" + person.getId() + "/media").header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/media-assets/" + asset.getId()).header("Authorization", bearer(reader)))
                .andExpect(status().isNotFound());
        mvc.perform(get(base + "/media-assets/" + asset.getId()).header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {"archived", "restricted", "erasure", "removed", "merged"})
    void hiddenMediaCannotLeakThroughPagingCoverDownloadOrAnotherVisiblePerson(String reason) throws Exception {
        Scope f = scope();
        MediaAsset visible = asset(f, "visible");
        MediaAsset hidden = asset(f, "hidden");
        FamilyMember open = newMember(f.tree(), "Visible fixture");
        open.setMediaAssets(new ArrayList<>(List.of(visible, hidden)));
        members.saveAndFlush(open);
        FamilyMember person = newMember(f.tree(), "Hidden fixture");
        person.setMediaAssets(new ArrayList<>(List.of(hidden)));
        switch (reason) {
            case "archived" -> person.setArchived(true);
            case "restricted" -> person.setVisibility(GenealogyVisibility.RESTRICTED);
            case "erasure" -> person.setErasurePending(true);
            case "removed" -> person.setDirectIdentifiersRemoved(true);
            case "merged" -> person.setMergedInto(open);
            default -> throw new AssertionError(reason);
        }
        members.saveAndFlush(person);
        f.album().setCoverUrl(hidden.getFileUrl());
        albums.saveAndFlush(f.album());
        for (String path : List.of("/media-assets?size=1", "/members/" + open.getId() + "/media?size=1")) {
            mvc.perform(get(f.base() + path).header("Authorization", bearer(f.reader())))
                    .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                    .andExpect(jsonPath("$.data.content[0].id").value(visible.getId()))
                    .andExpect(header().string("Cache-Control", "no-store"));
        }
        mvc.perform(get(f.base() + "/media-albums/" + f.album().getId() + "?size=1")
                        .header("Authorization", bearer(f.reader())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.assetCount").value(1))
                .andExpect(jsonPath("$.data.assets.totalElements").value(1))
                .andExpect(jsonPath("$.data.coverUrl").isEmpty())
                .andExpect(jsonPath("$.data.coverViewUrl").isEmpty());
        mvc.perform(get(f.base() + "/media-albums").header("Authorization", bearer(f.reader())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.content[0].assetCount").value(1));
        mvc.perform(get(f.base() + "/media-assets/" + hidden.getId() + "/download-url")
                        .header("Authorization", bearer(f.reader())))
                .andExpect(status().isNotFound());
        mvc.perform(patch(f.base() + "/media-assets/" + hidden.getId()).header("Authorization", bearer(f.reader()))
                        .contentType(APPLICATION_JSON).content("{\"caption\":\"must not expose response\"}"))
                .andExpect(status().isNotFound());
        mvc.perform(get(f.base() + "/members/" + person.getId() + "/media")
                        .header("Authorization", bearer(f.reader())))
                .andExpect(status().isNotFound());
        int ownerStatus = reason.equals("archived") || reason.equals("restricted") ? 200 : 404;
        mvc.perform(get(f.base() + "/media-assets/" + hidden.getId()).header("Authorization", bearer(f.owner())))
                .andExpect(status().is(ownerStatus));
    }

    @Test
    void branchClassificationFiltersBeforePagingAndLegacyUpdatePreservesIt() throws Exception {
        Scope f = scope();
        FamilyBranch branch = branch(f.tree());
        JsonNode created = json.readTree(mvc.perform(post(f.base() + "/media-albums")
                        .header("Authorization", bearer(f.owner())).contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Chi album", "branchId", branch.getId()))))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.data.treeId").value(f.tree().getId()))
                .andReturn().getResponse().getContentAsString()).path("data");
        long id = created.path("id").asLong();
        mvc.perform(get(f.base() + "/media-albums?branchId=" + branch.getId() + "&size=1")
                        .header("Authorization", bearer(f.reader())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(id));
        mvc.perform(get(f.base() + "/media-albums?unassigned=true").header("Authorization", bearer(f.reader())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(put(f.base() + "/media-albums/" + id).header("Authorization", bearer(f.owner()))
                        .contentType(APPLICATION_JSON).content("{\"name\":\"Renamed\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.branchId").value(branch.getId()));
        branch.setStatus(BranchStatus.ARCHIVED);
        branches.saveAndFlush(branch);
        mvc.perform(get(f.base() + "/media-albums?branchId=" + branch.getId()).header("Authorization", bearer(f.reader())))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.totalElements").value(1));
        mvc.perform(put(f.base() + "/media-albums/" + id + "/branch").header("Authorization", bearer(f.owner()))
                        .contentType(APPLICATION_JSON).content("{\"branchId\":null}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.branchId").isEmpty());
        assertThat(assets.countByAlbumId(id)).isZero();
    }

    @Test
    void assigningBranchChecksClanStateAndAuthorityWithoutMovingFiles() throws Exception {
        Scope f = scope();
        FamilyBranch own = branch(f.tree());
        MediaAsset original = asset(f, "unchanged");
        own.setHeadUser(f.reader());
        own.setManagementEnabled(true);
        own = branches.saveAndFlush(own);
        String path = f.base() + "/media-albums/" + f.album().getId() + "/branch";
        String payload = json.writeValueAsString(Map.of("branchId", own.getId()));
        mvc.perform(put(path).header("Authorization", bearer(f.reader())).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isForbidden());
        mvc.perform(put(path).header("Authorization", bearer(f.owner())).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isOk());
        FamilyBranch foreign = branch(newTree(newClan(newUser())));
        mvc.perform(put(path).header("Authorization", bearer(f.owner())).contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("branchId", foreign.getId()))))
                .andExpect(status().isNotFound());
        own.setStatus(BranchStatus.ARCHIVED);
        own = branches.saveAndFlush(own);
        mvc.perform(put(path).header("Authorization", bearer(f.owner())).contentType(APPLICATION_JSON).content(payload))
                .andExpect(status().isBadRequest());
        for (String invalid : List.of("{}", "{\"branchId\":0}")) {
            mvc.perform(put(path).header("Authorization", bearer(f.owner())).contentType(APPLICATION_JSON).content(invalid))
                    .andExpect(status().isBadRequest());
        }
        mvc.perform(get(f.base() + "/media-albums?branchId=" + own.getId() + "&unassigned=true")
                        .header("Authorization", bearer(f.owner())))
                .andExpect(status().isBadRequest());
        mvc.perform(get(f.base() + "/media-albums?size=101").header("Authorization", bearer(f.owner())))
                .andExpect(status().isBadRequest());
        assertThat(assets.findById(original.getId()).orElseThrow().getFileUrl()).isEqualTo(original.getFileUrl());
    }

    @Test
    void anotherClanCannotReadOrDetachLinkedMedia() throws Exception {
        Scope f = scope();
        MediaAsset asset = asset(f, "private");
        FamilyMember person = newMember(f.tree(), "Person");
        person.setMediaAssets(new ArrayList<>(List.of(asset)));
        members.saveAndFlush(person);
        Clan other = newClan(f.owner());
        mvc.perform(get("/api/v1/clans/" + other.getId() + "/members/" + person.getId() + "/media")
                        .header("Authorization", bearer(f.owner())))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/api/v1/clans/" + other.getId() + "/media-assets/" + asset.getId()
                        + "/members/" + person.getId()).header("Authorization", bearer(f.owner())))
                .andExpect(status().isNotFound());
    }

    private Scope scope() {
        User owner = newUser();
        User reader = newUser();
        Clan clan = newClan(owner);
        membership(reader, clan, MembershipStatus.ACTIVE);
        FamilyTree tree = newTree(clan);
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Fixture album").build());
        return new Scope(owner, reader, clan, tree, album);
    }

    private MediaAsset asset(Scope f, String name) {
        return assets.saveAndFlush(MediaAsset.builder().album(f.album()).uploader(f.reader())
                .mediaType(MediaType.IMAGE).fileUrl("https://example.test/" + name + ".jpg").build());
    }

    private FamilyBranch branch(FamilyTree tree) {
        FamilyBranch branch = new FamilyBranch();
        branch.setTree(tree);
        branch.setName("Fixture branch");
        branch.setRootMember(newMember(tree, "Root"));
        return branches.saveAndFlush(branch);
    }

    private record Scope(User owner, User reader, Clan clan, FamilyTree tree, MediaAlbum album) {
        String base() {
            return "/api/v1/clans/" + clan.getId();
        }
    }
}
