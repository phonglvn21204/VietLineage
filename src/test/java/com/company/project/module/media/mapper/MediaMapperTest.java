package com.company.project.module.media.mapper;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.media.dto.request.CreateMediaAlbumRequest;
import com.company.project.module.media.dto.request.CreateMediaAssetRequest;
import com.company.project.module.media.dto.response.MediaAlbumResponse;
import com.company.project.module.media.dto.response.MediaAssetResponse;
import com.company.project.module.media.entity.MediaAlbum;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.user.entity.User;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;

import static org.assertj.core.api.Assertions.assertThat;

class MediaMapperTest {

    private final MediaAlbumMapper albumMapper = Mappers.getMapper(MediaAlbumMapper.class);
    private final MediaAssetMapper assetMapper = Mappers.getMapper(MediaAssetMapper.class);

    @Test
    void toAlbumResponse_mapsCorrectly() {
        Clan clan = Clan.builder().id(99L).build();
        MediaAlbum album = MediaAlbum.builder()
                .id(1L)
                .clan(clan)
                .name("Ảnh Nhà Thờ")
                .description("Mô tả")
                .coverUrl("https://example.com/cover.jpg")
                .build();

        MediaAlbumResponse response = albumMapper.toResponse(album, 5L);

        assertThat(response.getId()).isEqualTo(1L);
        assertThat(response.getClanId()).isEqualTo(99L);
        assertThat(response.getName()).isEqualTo("Ảnh Nhà Thờ");
        assertThat(response.getAssetCount()).isEqualTo(5L);
    }

    @Test
    void toAlbumEntity_mapsCorrectly() {
        CreateMediaAlbumRequest request = CreateMediaAlbumRequest.builder()
                .name("Album Mới")
                .description("Mô tả mới")
                .coverUrl("https://example.com/cover2.jpg")
                .build();

        MediaAlbum album = albumMapper.toEntity(request);

        assertThat(album.getName()).isEqualTo("Album Mới");
        assertThat(album.getDescription()).isEqualTo("Mô tả mới");
        assertThat(album.getCoverUrl()).isEqualTo("https://example.com/cover2.jpg");
    }

    @Test
    void toAssetResponse_mapsCorrectly() {
        MediaAlbum album = MediaAlbum.builder().id(2L).name("Album Chân Dung").build();
        User uploader = User.builder().id(7L).fullName("Nguyễn Văn A").build();

        MediaAsset asset = MediaAsset.builder()
                .id(10L)
                .album(album)
                .uploader(uploader)
                .fileUrl("https://example.com/file.png")
                .thumbnailUrl("https://example.com/thumb.png")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/png")
                .fileSize(2048L)
                .caption("Chú thích ảnh")
                .build();

        MediaAssetResponse response = assetMapper.toResponse(asset);

        assertThat(response.getId()).isEqualTo(10L);
        assertThat(response.getAlbumId()).isEqualTo(2L);
        assertThat(response.getAlbumName()).isEqualTo("Album Chân Dung");
        assertThat(response.getUploaderId()).isEqualTo(7L);
        assertThat(response.getUploaderName()).isEqualTo("Nguyễn Văn A");
        assertThat(response.getFileUrl()).isEqualTo("https://example.com/file.png");
        assertThat(response.getMediaType()).isEqualTo(MediaType.IMAGE);
        assertThat(response.getCaption()).isEqualTo("Chú thích ảnh");
    }

    @Test
    void toAssetEntity_mapsCorrectly() {
        CreateMediaAssetRequest request = CreateMediaAssetRequest.builder()
                .fileUrl("https://example.com/upload.jpg")
                .mediaType(MediaType.IMAGE)
                .mimeType("image/jpeg")
                .fileSize(5000L)
                .caption("Hình ảnh")
                .build();

        MediaAsset asset = assetMapper.toEntity(request);

        assertThat(asset.getFileUrl()).isEqualTo("https://example.com/upload.jpg");
        assertThat(asset.getMediaType()).isEqualTo(MediaType.IMAGE);
        assertThat(asset.getMimeType()).isEqualTo("image/jpeg");
        assertThat(asset.getFileSize()).isEqualTo(5000L);
    }
}
