package com.company.project.module.website;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.module.website.dto.request.PostBlockInput;
import com.company.project.module.website.dto.request.UpdatePostRequest;
import com.company.project.module.website.enums.PostBlockType;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.support.PostInput;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

class UpdatePostRequestDecisionBoundaryTest {
    @Test
    void constructorRejectsNegativeVersionAndEmptyPatch() {
        assertInvalid(() -> new UpdatePostRequest(-1, "Title", null, false, null));
        assertInvalid(() -> new UpdatePostRequest(0, null, null, false, null));
    }

    @Test
    void excerptPresenceMustMatchValueSemantics() {
        assertInvalid(() -> new UpdatePostRequest(0, "Title", null, false, "excerpt",
                false, null, false, null));

        UpdatePostRequest clear = new UpdatePostRequest(0, null, null, true, null,
                false, null, false, null);
        assertThat(clear.excerptProvided()).isTrue();
        assertThat(clear.excerpt()).isNull();

        UpdatePostRequest trimmed = new UpdatePostRequest(0, null, null, true, "  excerpt  ",
                false, null, false, null);
        assertThat(trimmed.excerpt()).isEqualTo("excerpt");
    }

    @Test
    void coverAssetPresenceRejectsNonpositiveAndHiddenValuesButAllowsClear() {
        assertInvalid(() -> new UpdatePostRequest(0, null, null, false, null,
                true, 0L, false, null));
        assertInvalid(() -> new UpdatePostRequest(0, "Title", null, false, null,
                false, 1L, false, null));

        UpdatePostRequest clear = new UpdatePostRequest(0, null, null, false, null,
                true, null, false, null);
        assertThat(clear.coverAssetIdProvided()).isTrue();
        assertThat(clear.coverAssetId()).isNull();
    }

    @Test
    void blocksPresenceRejectsEmptyOversizedAndHiddenLists() {
        assertInvalid(() -> new UpdatePostRequest(0, null, null, false, null,
                false, null, true, List.of()));

        List<PostBlockInput> oversized = new ArrayList<>();
        for (int i = 0; i <= PostInput.MAX_BLOCKS; i++) {
            oversized.add(new PostBlockInput(PostBlockType.TEXT, "x", null, null));
        }
        assertInvalid(() -> new UpdatePostRequest(0, null, null, false, null,
                false, null, true, oversized));
        assertInvalid(() -> new UpdatePostRequest(0, "Title", null, false, null,
                false, null, false, List.of(new PostBlockInput(PostBlockType.TEXT, "x", null, null))));
    }

    @Test
    void blocksAreDefensivelyCopied() {
        List<PostBlockInput> mutable = new ArrayList<>();
        mutable.add(new PostBlockInput(PostBlockType.TEXT, "first", null, null));

        UpdatePostRequest request = new UpdatePostRequest(0, null, null, false, null,
                false, null, true, mutable);
        mutable.add(new PostBlockInput(PostBlockType.TEXT, "second", null, null));

        assertThat(request.blocks()).hasSize(1);
        assertThat(request.blocks().get(0).text()).isEqualTo("first");
    }

    @Test
    void parseDistinguishesOmittedAndExplicitNullFields() {
        UpdatePostRequest clear = UpdatePostRequest.parse("""
                {"version":2,"excerpt":null,"coverAssetId":null,"blocks":null}
                """);
        assertThat(clear.version()).isEqualTo(2);
        assertThat(clear.excerptProvided()).isTrue();
        assertThat(clear.coverAssetIdProvided()).isTrue();
        assertThat(clear.blocksProvided()).isTrue();
        assertThat(clear.excerpt()).isNull();
        assertThat(clear.coverAssetId()).isNull();
        assertThat(clear.blocks()).isNull();
    }

    private void assertInvalid(java.util.function.Supplier<UpdatePostRequest> action) {
        assertThatThrownBy(action::get).isInstanceOf(WebsiteException.class);
    }
}
