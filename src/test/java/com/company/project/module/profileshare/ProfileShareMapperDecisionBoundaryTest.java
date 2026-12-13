package com.company.project.module.profileshare;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.profileshare.entity.ProfileShare;
import com.company.project.module.profileshare.mapper.ProfileShareMapper;
import com.company.project.module.user.entity.User;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class ProfileShareMapperDecisionBoundaryTest {
    private final ProfileShareMapper mapper = new ProfileShareMapper();

    @Test
    void memberProjectionIncludesOnlySelectedNonNullFieldsAndLegacyDateFallback() {
        FamilyMember member = FamilyMember.builder()
                .fullName("Member")
                .avatarUrl("https://example.test/avatar.png")
                .dateOfBirth(LocalDate.of(1990, 1, 2))
                .hometown(null)
                .biography("Bio")
                .build();
        ProfileShare share = share("fullName,avatarUrl,birthDate,hometown,biography");
        share.setMember(member);

        var response = mapper.publicProfile(share);

        assertThat(response.kind()).isEqualTo("MEMBER");
        assertThat(response.fields()).containsEntry("fullName", "Member")
                .containsEntry("avatarUrl", "https://example.test/avatar.png")
                .containsEntry("biography", "Bio")
                .doesNotContainKey("hometown");
        assertThat(response.fields().get("birthDate")).isNotNull();
    }

    @Test
    void userProjectionUsesUserFieldsAndDropsUnsupportedNames() {
        User user = User.builder().fullName("User").avatarUrl("http://example.test/a.png").build();
        ProfileShare share = share("fullName,avatarUrl,biography");
        share.setUser(user);

        var response = mapper.publicProfile(share);

        assertThat(response.kind()).isEqualTo("USER");
        assertThat(response.fields()).containsEntry("fullName", "User")
                .containsEntry("avatarUrl", "http://example.test/a.png")
                .doesNotContainKey("biography");
    }

    @Test
    void avatarRejectsCredentialsQueryFragmentMissingHostAndMalformedUrls() {
        for (String value : new String[]{
                "https://user:pass@example.test/a.png",
                "https://example.test/a.png?token=secret",
                "https://example.test/a.png#fragment",
                "https:/missing-host.png",
                "not a uri %"
        }) {
            ProfileShare share = share("avatarUrl");
            share.setUser(User.builder().avatarUrl(value).build());
            assertThat(mapper.publicProfile(share).fields()).doesNotContainKey("avatarUrl");
        }
    }

    @Test
    void nullAvatarIsNotPublishedAndFieldParsingIsSortedDistinctSet() {
        ProfileShare share = share("fullName,avatarUrl,fullName");
        share.setUser(User.builder().fullName("User").avatarUrl(null).build());

        assertThat(mapper.fields(share)).containsExactly("avatarUrl", "fullName");
        assertThat(mapper.publicProfile(share).fields()).containsOnlyKeys("fullName");
    }

    private ProfileShare share(String selected) {
        ProfileShare share = new ProfileShare();
        share.setSelectedFields(selected);
        return share;
    }
}
