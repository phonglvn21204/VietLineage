package com.company.project.module.website;

import com.company.project.module.website.dto.request.WebsiteSelectionRequest;
import com.company.project.module.website.exception.WebsiteException;
import java.util.stream.Collectors;
import java.util.stream.LongStream;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class WebsiteSelectionRequestDecisionBoundaryTest {
    @Test
    void guestSelectionsAreOptionalButPersistedWhenExplicitlyProvided() {
        WebsiteSelectionRequest minimal = WebsiteSelectionRequest.parse(
                "{\"version\":2,\"treeIds\":[1,2],\"eventIds\":[],\"albumIds\":[]}");
        assertThat(minimal.version()).isEqualTo(2);
        assertThat(minimal.treeIds()).containsExactly(1L, 2L);
        assertThat(minimal.guestEventIds()).isEmpty();
        assertThat(minimal.guestAlbumIds()).isEmpty();
        assertThat(minimal.guestTreeIds()).isEmpty();

        WebsiteSelectionRequest guests = WebsiteSelectionRequest.parse(
                "{\"version\":3,\"treeIds\":[],\"eventIds\":[],\"albumIds\":[],"
                        + "\"guestEventIds\":[11],\"guestAlbumIds\":[12],\"guestTreeIds\":[13]}");
        assertThat(guests.guestEventIds()).containsExactly(11L);
        assertThat(guests.guestAlbumIds()).containsExactly(12L);
        assertThat(guests.guestTreeIds()).containsExactly(13L);
    }

    @Test
    void requiredSelectionsRejectMissingNonArrayOrOversizedCollections() {
        assertInvalid("{\"version\":0,\"eventIds\":[],\"albumIds\":[]}");
        assertInvalid(body("{}"));
        assertInvalid(body("null"));

        String tooMany = LongStream.rangeClosed(1, 31)
                .mapToObj(Long::toString)
                .collect(Collectors.joining(",", "[", "]"));
        assertInvalid(body(tooMany));
    }

    @Test
    void idsMustBePositiveUniqueLongIntegers() {
        assertInvalid(body("[1.5]"));
        assertInvalid(body("[9223372036854775808]"));
        assertInvalid(body("[0]"));
        assertInvalid(body("[-1]"));
        assertInvalid(body("[1,1]"));
        assertInvalid("{\"version\":0,\"treeIds\":[],\"eventIds\":[],\"albumIds\":[],\"guestTreeIds\":[0]}");
    }

    private String body(String treeIds) {
        return "{\"version\":0,\"treeIds\":" + treeIds + ",\"eventIds\":[],\"albumIds\":[]}";
    }

    private void assertInvalid(String body) {
        assertThatThrownBy(() -> WebsiteSelectionRequest.parse(body))
                .isInstanceOf(WebsiteException.class)
                .extracting("errorCode").isEqualTo("WEBSITE_INVALID_REQUEST");
    }
}
