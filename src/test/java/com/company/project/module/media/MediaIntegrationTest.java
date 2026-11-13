package com.company.project.module.media;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.entity.ClanRole;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanRoleRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.media.dto.request.CreateMediaAlbumRequest;
import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.dto.request.UpdateMediaAlbumRequest;
import com.company.project.module.media.dto.request.UpdateMediaAssetRequest;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MvcResult;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MediaIntegrationTest extends GenealogyTestFixture {

    @Autowired
    private MediaAlbumRepository albums;

    @Autowired
    private MediaAssetRepository assets;

    @Autowired
    private ClanRoleRepository roles;

    private User owner;
    private User manager;
    private User member;
    private User stranger;
    private Clan clan;

    @BeforeEach
    void setUpTestData() {
        owner = newUser();
        manager = newUser();
        member = newUser();
        stranger = newUser();

        clan = newClan(owner);

        // Owner membership
        membership(owner, clan, MembershipStatus.ACTIVE);

        // Manager membership with CLAN_MANAGER role
        ClanRole managerRole = roles.saveAndFlush(ClanRole.builder()
                .clan(clan)
                .code(ClanRoleType.CLAN_MANAGER)
                .name("Clan Manager")
                .build());
        memberships.saveAndFlush(ClanMembership.builder()
                .clan(clan)
                .user(manager)
                .role(managerRole)
                .status(MembershipStatus.ACTIVE)
                .joinedAt(LocalDateTime.now())
                .build());

        // Regular active member
        ClanRole memberRole = roles.saveAndFlush(ClanRole.builder()
                .clan(clan)
                .code(ClanRoleType.CLAN_MEMBER)
                .name("Clan Member")
                .build());
        memberships.saveAndFlush(ClanMembership.builder()
                .clan(clan)
                .user(member)
                .role(memberRole)
                .status(MembershipStatus.ACTIVE)
                .joinedAt(LocalDateTime.now())
                .build());
    }

    // =========================================================================
    // 1. ALBUM TESTS
    // =========================================================================

    @Test
    void createAlbum_asOwnerOrManager_succeeds() throws Exception {
        CreateMediaAlbumRequest req = CreateMediaAlbumRequest.builder()
                .name("Nhà Thờ Tổ")
                .description("Ảnh từ đường họ Nguyễn")
                .coverUrl("https://example.com/cover.jpg")
                .build();

        mvc.perform(post("/api/v1/clans/{clanId}/media-albums", clan.getId())
                        .header("Authorization", bearer(owner))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.name").value("Nhà Thờ Tổ"))
                .andExpect(jsonPath("$.data.description").value("Ảnh từ đường họ Nguyễn"))
                .andExpect(jsonPath("$.data.assetCount").value(0));

        // Manager can also create album
        CreateMediaAlbumRequest req2 = CreateMediaAlbumRequest.builder()
                .name("Lễ Hội Truyền Thống")
                .build();
        mvc.perform(post("/api/v1/clans/{clanId}/media-albums", clan.getId())
                        .header("Authorization", bearer(manager))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(req2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.name").value("Lễ Hội Truyền Thống"));
    }

    @Test
    void createAlbum_asRegularMember_forbidden() throws Exception {
        CreateMediaAlbumRequest req = CreateMediaAlbumRequest.builder()
                .name("Unauthorized Album")
                .build();

        mvc.perform(post("/api/v1/clans/{clanId}/media-albums", clan.getId())
                        .header("Authorization", bearer(member))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isForbidden());
    }

    @Test
    void createAlbum_duplicateName_conflict() throws Exception {
        CreateMediaAlbumRequest req = CreateMediaAlbumRequest.builder()
                .name("Khu Lăng Mộ")
                .build();

        mvc.perform(post("/api/v1/clans/{clanId}/media-albums", clan.getId())
                        .header("Authorization", bearer(owner))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated());

        mvc.perform(post("/api/v1/clans/{clanId}/media-albums", clan.getId())
                        .header("Authorization", bearer(owner))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("DUPLICATE_ALBUM_NAME"));
    }

    @Test
    void listAlbums_andGetDetail_succeeds() throws Exception {
        MediaAlbum album1 = albums.saveAndFlush(MediaAlbum.builder()
                .clan(clan)
                .name("Album 1")
                .description("Desc 1")
                .build());
        MediaAlbum album2 = albums.saveAndFlush(MediaAlbum.builder()
                .clan(clan)
                .name("Album 2")
                .build());

        // Regular member can read albums
        mvc.perform(get("/api/v1/clans/{clanId}/media-albums", clan.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value(200))
                .andExpect(jsonPath("$.data.totalElements").value(2));

        // Get detail of album1
        mvc.perform(get("/api/v1/clans/{clanId}/media-albums/{albumId}", clan.getId(), album1.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Album 1"))
                .andExpect(jsonPath("$.data.assetCount").value(0));
    }

    @Test
    void updateAlbum_succeeds() throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder()
                .clan(clan)
                .name("Tên Cũ")
                .build());

        UpdateMediaAlbumRequest req = UpdateMediaAlbumRequest.builder()
                .name("Tên Mới")
                .description("Mô tả mới")
                .coverUrl("https://example.com/new.png")
                .build();

        mvc.perform(put("/api/v1/clans/{clanId}/media-albums/{albumId}", clan.getId(), album.getId())
                        .header("Authorization", bearer(manager))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.name").value("Tên Mới"))
                .andExpect(jsonPath("$.data.description").value("Mô tả mới"));
    }

    @Test
    void deleteAlbum_emptyAlbum_succeeds() throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder()
                .clan(clan)
                .name("Album Xóa")
                .build());

        mvc.perform(delete("/api/v1/clans/{clanId}/media-albums/{albumId}", clan.getId(), album.getId())
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isNoContent());

        assertThat(albums.existsById(album.getId())).isFalse();
    }

    @Test
    void deleteAlbum_nonEmptyWithoutCascade_conflict() throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder()
                .clan(clan)
                .name("Album Có Ảnh")
                .build());

        assets.saveAndFlush(MediaAsset.builder()
                .album(album)
                .uploader(owner)
                .fileUrl("https://example.com/photo.jpg")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(1024L)
                .build());

        mvc.perform(delete("/api/v1/clans/{clanId}/media-albums/{albumId}", clan.getId(), album.getId())
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errorCode").value("ALBUM_NOT_EMPTY"));
    }

    @Test
    void deleteAlbum_nonEmptyWithCascade_succeeds() throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder()
                .clan(clan)
                .name("Album Cascade")
                .build());

        MediaAsset asset = assets.saveAndFlush(MediaAsset.builder()
                .album(album)
                .uploader(owner)
                .fileUrl("https://example.com/photo.jpg")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(1024L)
                .build());

        mvc.perform(delete("/api/v1/clans/{clanId}/media-albums/{albumId}?cascade=true", clan.getId(), album.getId())
                        .header("Authorization", bearer(owner)))
                .andExpect(status().isNoContent());

        assertThat(albums.existsById(album.getId())).isFalse();
        assertThat(assets.existsById(asset.getId())).isFalse();
    }

    // =========================================================================
    // 2. ASSET TESTS
    // =========================================================================

    @Test
    void createAsset_asMember_succeeds() throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder()
                .clan(clan)
                .name("Tư Liệu Cổ")
                .build());

        CreateMediaAssetRequest req = CreateMediaAssetRequest.builder()
                .albumId(album.getId())
                .fileUrl("https://storage.vietlineage.vn/media/sac-phong-1802.jpg")
                .thumbnailUrl("https://storage.vietlineage.vn/media/thumb-sac-phong.jpg")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(2048576L)
                .caption("Sắc phong thời vua Gia Long")
                .build();

        mvc.perform(post("/api/v1/clans/{clanId}/media-assets", clan.getId())
                        .header("Authorization", bearer(member))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value(201))
                .andExpect(jsonPath("$.data.caption").value("Sắc phong thời vua Gia Long"))
                .andExpect(jsonPath("$.data.albumId").value(album.getId()))
                .andExpect(jsonPath("$.data.albumName").value("Tư Liệu Cổ"))
                .andExpect(jsonPath("$.data.uploaderId").value(member.getId()));
    }

    @Test
    void mediaDownloadUrl_requiresMembershipAndAssetInClan() throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Private Album").build());
        MediaAsset asset = assets.saveAndFlush(MediaAsset.builder()
                .album(album).uploader(owner).fileUrl("https://example.com/external.jpg")
                .mediaType(MediaType.IMAGE).mimeType("image/jpeg").fileSize(100L).build());

        mvc.perform(get("/api/v1/clans/{clanId}/media-assets/{assetId}/download-url", clan.getId(), asset.getId())
                        .header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/clans/{clanId}/media-assets/{assetId}/download-url", clan.getId(), asset.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isBadRequest());
        Clan otherClan = newClan(stranger);
        membership(stranger, otherClan, MembershipStatus.ACTIVE);
        mvc.perform(get("/api/v1/clans/{clanId}/media-assets/{assetId}/download-url", otherClan.getId(), asset.getId())
                        .header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound());
    }

    @Test
    void createAsset_invalidSizeOrMime_failsValidation() throws Exception {
        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Album A").build());

        // File size exceeds 20MB limit
        CreateMediaAssetRequest reqBig = CreateMediaAssetRequest.builder()
                .albumId(album.getId())
                .fileUrl("https://storage.vietlineage.vn/media/large.mp4")
                .mediaType(MediaType.VIDEO)
                .mimeType("video/mp4")
                .fileSize(25L * 1024 * 1024)
                .build();

        mvc.perform(post("/api/v1/clans/{clanId}/media-assets", clan.getId())
                        .header("Authorization", bearer(member))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(reqBig)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errorCode").value("INVALID_MEDIA_REQUEST"));

        // Unsupported MIME type
        CreateMediaAssetRequest reqMime = CreateMediaAssetRequest.builder()
                .albumId(album.getId())
                .fileUrl("https://storage.vietlineage.vn/media/virus.exe")
                .mediaType(MediaType.IMAGE)
                .mimeType("application/x-msdownload")
                .fileSize(1024L)
                .build();

        mvc.perform(post("/api/v1/clans/{clanId}/media-assets", clan.getId())
                        .header("Authorization", bearer(member))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(reqMime)))
                .andExpect(status().isBadRequest());
    }

    @Test
    void listAssets_filterByAlbumAndMediaType_succeeds() throws Exception {
        MediaAlbum album1 = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Alb 1").build());
        MediaAlbum album2 = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Alb 2").build());

        assets.saveAndFlush(MediaAsset.builder().album(album1).uploader(owner).fileUrl("https://ex.com/1.jpg")
                .mediaType(MediaType.IMAGE).mimeType("image/jpeg").fileSize(100L).build());
        assets.saveAndFlush(MediaAsset.builder().album(album1).uploader(owner).fileUrl("https://ex.com/2.pdf")
                .mediaType(MediaType.DOCUMENT).mimeType("application/pdf").fileSize(200L).build());
        assets.saveAndFlush(MediaAsset.builder().album(album2).uploader(owner).fileUrl("https://ex.com/3.jpg")
                .mediaType(MediaType.IMAGE).mimeType("image/jpeg").fileSize(300L).build());

        // Clan wide
        mvc.perform(get("/api/v1/clans/{clanId}/media-assets", clan.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(3));

        // Filter by album1
        mvc.perform(get("/api/v1/clans/{clanId}/media-assets?albumId={albumId}", clan.getId(), album1.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(2));

        // Filter by album1 and mediaType=DOCUMENT
        mvc.perform(get("/api/v1/clans/{clanId}/media-assets?albumId={albumId}&mediaType=DOCUMENT",
                        clan.getId(), album1.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void updateAsset_andDeleteAsset_succeeds() throws Exception {
        MediaAlbum album1 = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Alb A").build());
        MediaAlbum album2 = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Alb B").build());

        MediaAsset asset = assets.saveAndFlush(MediaAsset.builder()
                .album(album1)
                .uploader(member)
                .fileUrl("https://example.com/asset.jpg")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(1000L)
                .caption("Caption ban đầu")
                .build());

        // Member updates own asset (change caption, move to album2)
        UpdateMediaAssetRequest updateReq = UpdateMediaAssetRequest.builder()
                .albumId(album2.getId())
                .caption("Caption mới")
                .build();

        mvc.perform(patch("/api/v1/clans/{clanId}/media-assets/{assetId}", clan.getId(), asset.getId())
                        .header("Authorization", bearer(member))
                        .contentType(APPLICATION_JSON)
                        .content(json.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.caption").value("Caption mới"))
                .andExpect(jsonPath("$.data.albumId").value(album2.getId()));

        // Delete asset
        mvc.perform(delete("/api/v1/clans/{clanId}/media-assets/{assetId}", clan.getId(), asset.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isNoContent());

        assertThat(assets.existsById(asset.getId())).isFalse();
    }

    // =========================================================================
    // 3. MEMBER MEDIA INTEGRATION & FOREIGN KEY IN-USE
    // =========================================================================

    @Test
    void assignAndRemoveAssetFromFamilyMember_succeeds() throws Exception {
        FamilyTree tree = newTree(clan);
        FamilyMember famMember = newMember(tree, "Nguyễn Văn Tổ");

        MediaAlbum album = albums.saveAndFlush(MediaAlbum.builder().clan(clan).name("Chân Dung").build());
        MediaAsset asset = assets.saveAndFlush(MediaAsset.builder()
                .album(album)
                .uploader(owner)
                .fileUrl("https://example.com/chan-dung-cu-to.jpg")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(5000L)
                .caption("Cụ tổ đời thứ nhất")
                .build());

        // Assign to member (as manager)
        mvc.perform(post("/api/v1/clans/{clanId}/media-assets/{assetId}/members/{memberId}",
                        clan.getId(), asset.getId(), famMember.getId())
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isNoContent());

        // List member assets
        mvc.perform(get("/api/v1/clans/{clanId}/members/{memberId}/media", clan.getId(), famMember.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].id").value(asset.getId()));

        // Unlink asset from member
        mvc.perform(delete("/api/v1/clans/{clanId}/media-assets/{assetId}/members/{memberId}",
                        clan.getId(), asset.getId(), famMember.getId())
                        .header("Authorization", bearer(manager)))
                .andExpect(status().isNoContent());

        // Member has 0 assets
        mvc.perform(get("/api/v1/clans/{clanId}/members/{memberId}/media", clan.getId(), famMember.getId())
                        .header("Authorization", bearer(member)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(0));
    }

    @Test
    void strangerAccess_returns404Or401() throws Exception {
        // Without auth
        mvc.perform(get("/api/v1/clans/{clanId}/media-albums", clan.getId()))
                .andExpect(status().isUnauthorized());

        // Stranger (not member of clan) receives 404 (prevent clan probing)
        mvc.perform(get("/api/v1/clans/{clanId}/media-albums", clan.getId())
                        .header("Authorization", bearer(stranger)))
                .andExpect(status().isNotFound());
    }
}
