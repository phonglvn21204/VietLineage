package com.company.project.module.website;

import com.company.project.module.website.dto.request.PostBlockInput;
import com.company.project.module.website.enums.PostBlockType;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.PostInput;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.util.LinkedMultiValueMap;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PostInputBoundaryTest {
    private static final ObjectMapper JSON = new ObjectMapper();

    private ObjectNode blocks(String raw) throws Exception {
        return JSON.createObjectNode().set("blocks", JSON.readTree(raw));
    }

    @ParameterizedTest
    @ValueSource(strings = {"[]", "{}", "true", "[null]", "[1]", "[{}]", "[{\"type\":4}]",
            "[{\"type\":\"UNKNOWN\"}]", "[{\"type\":\"TEXT\",\"text\":\"ok\",\"assetId\":1}]",
            "[{\"type\":\"IMAGE\",\"assetId\":1,\"text\":\"hidden\"}]",
            "[{\"type\":\"IMAGE\",\"assetId\":1,\"caption\":1}]"})
    void malformedBlocksCannotSmuggleInconsistentFields(String raw) throws Exception {
        var body = blocks(raw);
        assertThatThrownBy(() -> PostInput.blocks(body)).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "0", "-1", "1.5", "9223372036854775808", "\"1\"", "true", "{}"})
    void mediaBlocksRequireAnExactPositiveLongAssetId(String raw) throws Exception {
        var body = blocks("[{\"type\":\"IMAGE\",\"assetId\":" + raw + "}]");
        assertThatThrownBy(() -> PostInput.blocks(body)).isInstanceOf(WebsiteException.class);
        var cover = JSON.createObjectNode().set("coverAssetId", JSON.readTree(raw));
        if (!raw.equals("null")) {
            assertThatThrownBy(() -> PostInput.coverAssetId(cover)).isInstanceOf(WebsiteException.class);
        }
    }

    @Test
    void textAndMediaBoundsAreInclusiveAndCumulative() {
        ObjectNode body = JSON.createObjectNode();
        ArrayNode rows = body.putArray("blocks");
        for (int i = 0; i < 5; i++) {
            rows.addObject().put("type", "TEXT").put("text", "a".repeat(10000));
        }
        assertThat(PostInput.blocks(body)).hasSize(5);
        rows.addObject().put("type", "TEXT").put("text", "b");
        assertThatThrownBy(() -> PostInput.blocks(body)).isInstanceOf(WebsiteException.class);
        rows.removeAll();
        for (int i = 0; i < 30; i++) {
            rows.addObject().put("type", "TEXT").put("text", "ok");
        }
        assertThat(PostInput.blocks(body)).hasSize(30);
        rows.addObject().put("type", "TEXT").put("text", "ok");
        assertThatThrownBy(() -> PostInput.blocks(body)).isInstanceOf(WebsiteException.class);
        rows.removeAll();
        for (int i = 0; i < 15; i++) {
            rows.addObject().put("type", "IMAGE").put("assetId", i + 1);
        }
        assertThat(PostInput.blocks(body)).hasSize(15);
        rows.addObject().put("type", "FILE").put("assetId", 100);
        assertThatThrownBy(() -> PostInput.blocks(body)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void captionsExcerptAndOptionalMediaFieldsRetainTheirDistinctMeanings() throws Exception {
        assertThat(PostInput.blocks(JSON.createObjectNode())).isNull();
        assertThat(PostInput.blocks(blocks("null"))).isNull();
        var parsed = PostInput.blocks(blocks("[{\"type\":\"IMAGE\",\"assetId\":1,\"caption\":\"  \"},"
                + "{\"type\":\"VIDEO\",\"assetId\":2,\"caption\":null},"
                + "{\"type\":\"FILE\",\"assetId\":3,\"caption\":\"  record  \"}]")).get(2);
        assertThat(parsed.caption()).isEqualTo("record");
        assertThat(PostInput.coverAssetId(JSON.createObjectNode())).isNull();
        assertThat(PostInput.coverAssetId(JSON.createObjectNode().putNull("coverAssetId"))).isNull();
        assertThat(PostInput.coverAssetId(JSON.createObjectNode().put("coverAssetId", Long.MAX_VALUE))).isEqualTo(Long.MAX_VALUE);
        assertThat(PostInput.excerpt(JSON.createObjectNode())).isNull();
        assertThat(PostInput.excerpt(JSON.createObjectNode().putNull("excerpt"))).isNull();
        assertThat(PostInput.excerpt(JSON.createObjectNode().put("excerpt", " title "))).isEqualTo("title");
        assertThatThrownBy(() -> PostInput.excerpt(JSON.createObjectNode().put("excerpt", true))).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> PostInput.excerpt("x".repeat(256))).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> PostInput.blocks(blocks("[{\"type\":\"IMAGE\",\"assetId\":1,\"caption\":\"" + "a".repeat(256) + "\"}]")))
                .isInstanceOf(WebsiteException.class);
    }

    @Test
    void derivedContentUsesTextThenCaptionThenTitleWithoutLeakingAssetMetadata() {
        var text = new PostBlockInput(PostBlockType.TEXT, "First", null, null);
        var second = new PostBlockInput(PostBlockType.TEXT, "Second", null, null);
        var image = new PostBlockInput(PostBlockType.IMAGE, null, 42L, "Caption");
        assertThat(PostInput.deriveContent("Title", " Explicit ", List.of(image))).isEqualTo("Explicit");
        assertThat(PostInput.deriveContent("Title", null, List.of(text, image, second))).isEqualTo("First\n\nSecond");
        assertThat(PostInput.deriveContent("Title", null, List.of(image))).isEqualTo("Caption");
        assertThat(PostInput.deriveContent("Title", null, List.of(new PostBlockInput(PostBlockType.IMAGE, null, 1L, null))))
                .isEqualTo("Title");
        assertThatThrownBy(() -> PostInput.deriveContent("Title", null, null)).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> PostInput.deriveContent("Title", null, List.of())).isInstanceOf(WebsiteException.class);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "../file", "dir/file", "dir\\file", "name\u0001.pdf"})
    void downloadNamesCannotEscapeOrInjectControlCharacters(String name) {
        assertThatThrownBy(() -> PostInput.fileName(name)).isInstanceOf(WebsiteException.class);
    }

    @Test
    void namesDispositionAndQueryLimitsAreEnforced() {
        assertThat(PostInput.fileName("  proof.pdf  ")).isEqualTo("proof.pdf");
        assertThatThrownBy(() -> PostInput.fileName("x".repeat(256))).isInstanceOf(WebsiteException.class);
        assertThat(PostInput.inlineDisposition(null)).isTrue();
        assertThat(PostInput.inlineDisposition("inline")).isTrue();
        assertThat(PostInput.inlineDisposition("attachment")).isFalse();
        assertThatThrownBy(() -> PostInput.inlineDisposition("INLINE")).isInstanceOf(WebsiteException.class);
        assertThatThrownBy(() -> PostInput.noBody("")).isInstanceOf(WebsiteException.class);
        PostInput.noBody(null);
        var query = new LinkedMultiValueMap<String, String>();
        assertThat(PostInput.page(query, "page", 0)).isZero();
        query.add("page", "2147483648");
        assertThatThrownBy(() -> PostInput.page(query, "page", 0)).isInstanceOf(WebsiteException.class);
        query.clear();
        query.add("page", "1");
        query.add("page", "2");
        assertThatThrownBy(() -> PostInput.query(query, Set.of("page"))).isInstanceOf(WebsiteException.class);
        query.clear();
        query.add("size", "0");
        assertThatThrownBy(() -> PostInput.page(query, "size", 20)).isInstanceOf(WebsiteException.class);
        query.set("size", "101");
        assertThatThrownBy(() -> PostInput.page(query, "size", 20)).isInstanceOf(WebsiteException.class);
    }
}
