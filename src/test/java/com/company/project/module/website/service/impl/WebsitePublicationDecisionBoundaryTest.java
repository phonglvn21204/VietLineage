package com.company.project.module.website.service.impl;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.audit.entity.AuditLog;
import com.company.project.module.audit.repository.AuditLogRepository;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.website.dto.request.UpdateWebsiteRequest;
import com.company.project.module.website.dto.request.WebsiteCommandRequest;
import com.company.project.module.website.dto.request.WebsiteSelectionRequest;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.enums.WebsiteVisibility;
import com.company.project.module.website.exception.WebsiteException;
import com.company.project.module.website.mapper.WebsiteMapper;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.PostRepository;
import com.company.project.module.website.repository.WebsiteThemeRepository;
import com.company.project.module.website.support.WebsiteAuthorization;
import com.company.project.module.website.support.WebsiteSharingPolicy;
import jakarta.persistence.EntityManager;
import jakarta.persistence.TypedQuery;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.http.HttpStatus;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Service decisions only; persistence, rollback and sharing approval remain integration-test concerns. */
class WebsitePublicationDecisionBoundaryTest {
    private final ClanWebsiteRepository websites = mock(ClanWebsiteRepository.class);
    private final WebsiteAuthorization auth = mock(WebsiteAuthorization.class);
    private final AuditLogRepository audits = mock(AuditLogRepository.class);
    private final WebsiteSharingPolicy policy = mock(WebsiteSharingPolicy.class);
    private final PostRepository posts = mock(PostRepository.class);
    private final WebsiteThemeRepository themes = mock(WebsiteThemeRepository.class);
    private final EntityManager em = mock(EntityManager.class);
    private final WebsiteServiceImpl service = new WebsiteServiceImpl(websites, auth, mock(WebsiteMapper.class), audits,
            em, policy, posts, themes);
    private final User owner = User.builder().id(1L).build();
    private final Clan clan = Clan.builder().id(10L).owner(owner).name("Nguyễn Synthetic").build();
    private ClanWebsite website;

    @BeforeEach
    void setup() {
        website = ClanWebsite.builder().id(20L).clan(clan).slug("synthetic-clan").title("Synthetic title")
                .description("Synthetic description").theme("DEFAULT").visibility(WebsiteVisibility.PRIVATE)
                .isPublished(false).version(4).audienceEpoch(1).accessEpoch(2).build();
        when(auth.owner(1L, 10L, false)).thenReturn(clan);
        when(auth.owner(1L, 10L, true)).thenReturn(clan);
        when(websites.lockId(10L)).thenReturn(Optional.of(20L));
        when(websites.findById(20L)).thenReturn(Optional.of(website));
        when(websites.findByClanId(10L)).thenReturn(Optional.of(website));
        when(em.getReference(User.class, 1L)).thenReturn(owner);
    }

    @ParameterizedTest
    @ValueSource(strings = {"title", "description", "visibility"})
    void aThemeChangeCannotSmuggleTextOrAudienceChangesIntoAPublishedWebsite(String field) {
        website.setIsPublished(true);
        UpdateWebsiteRequest request = new UpdateWebsiteRequest(4,
                field.equals("title") ? "Updated title" : null,
                field.equals("description") ? "Updated description" : null, "NEW_THEME",
                field.equals("visibility") ? WebsiteVisibility.PUBLIC : null);

        error("WEBSITE_STATE_CONFLICT", HttpStatus.CONFLICT, () -> service.update(1L, 10L, request));

        assertOriginalMetadata();
        assertThat(website.getIsPublished()).isTrue();
        verifyNoInteractions(themes, policy, posts);
        noWrites();
    }

    @Test
    void aDescriptionOnlyDraftEditPreservesItsIdentityAudienceAndTitleAndRecordsItsActor() {
        service.update(1L, 10L, new UpdateWebsiteRequest(4, null, "Updated description", null, null));

        assertThat(website.getDescription()).isEqualTo("Updated description");
        assertThat(website.getTitle()).isEqualTo("Synthetic title");
        assertThat(website.getSlug()).isEqualTo("synthetic-clan");
        assertThat(website.getTheme()).isEqualTo("DEFAULT");
        assertThat(website.getVisibility()).isEqualTo(WebsiteVisibility.PRIVATE);
        assertThat(website.getAudienceEpoch()).isEqualTo(1);
        assertThat(website.getAccessEpoch()).isEqualTo(2);
        assertThat(website.getIsPublished()).isFalse();
        assertAudit("WEBSITE_UPDATE");
        verifyNoInteractions(themes, policy, posts);
    }

    @ParameterizedTest
    @ValueSource(strings = {"description", "theme", "visibility"})
    void unchangedMetadataIsRejectedBeforeWritesOrAudit(String field) {
        UpdateWebsiteRequest request = new UpdateWebsiteRequest(4, null,
                field.equals("description") ? "Synthetic description" : null,
                field.equals("theme") ? "DEFAULT" : null,
                field.equals("visibility") ? WebsiteVisibility.PRIVATE : null);

        error("WEBSITE_INVALID_REQUEST", HttpStatus.BAD_REQUEST, () -> service.update(1L, 10L, request));

        assertOriginalMetadata();
        verifyNoInteractions(themes, policy, posts);
        noWrites();
    }

    @Test
    void directPublicationWithoutDisclosureAcknowledgementFailsBeforeAuthorityOrWebsiteLookup() {
        error("WEBSITE_INVALID_REQUEST", HttpStatus.BAD_REQUEST,
                () -> service.publish(1L, 10L, new WebsiteCommandRequest(4, false)));

        assertThat(website.getIsPublished()).isFalse();
        assertThat(website.getPublishedOwnerId()).isNull();
        verifyNoInteractions(auth, websites, themes, policy, audits);
    }

    @Test
    void anUnregisteredLegacyThemeCannotGainPublicationApproval() {
        website.setTheme("LEGACY_THEME");
        when(themes.existsByCode("LEGACY_THEME")).thenReturn(false);

        error("WEBSITE_STATE_CONFLICT", HttpStatus.CONFLICT,
                () -> service.publish(1L, 10L, new WebsiteCommandRequest(4, true)));

        assertThat(website.getTheme()).isEqualTo("LEGACY_THEME");
        assertThat(website.getIsPublished()).isFalse();
        assertThat(website.getPublishedOwnerId()).isNull();
        assertThat(website.getPublishedAt()).isNull();
        assertThat(website.getPublishedAudienceEpoch()).isNull();
        noWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"omitted", "explicit-null"})
    void legacySelectionsKeepTheirMemberResourcesWithoutImplicitGuestAccess(String legacyShape) {
        String guestFields = legacyShape.equals("omitted") ? ""
                : ",\"guestEventIds\":null,\"guestAlbumIds\":null,\"guestTreeIds\":null";
        String stored = "{\"version\":77,\"treeIds\":[31,32],\"eventIds\":[41],\"albumIds\":[51]" + guestFields + "}";
        website.setSelectionJson(stored);

        var result = service.selection(1L, 10L);

        assertThat(result.configured()).isTrue();
        assertThat(result.version()).isEqualTo(4);
        assertThat(result.treeIds()).containsExactly(31L, 32L);
        assertThat(result.eventIds()).containsExactly(41L);
        assertThat(result.albumIds()).containsExactly(51L);
        assertThat(result.guestTreeIds()).isEmpty();
        assertThat(result.guestEventIds()).isEmpty();
        assertThat(result.guestAlbumIds()).isEmpty();
        assertThat(website.getSelectionJson()).isEqualTo(stored);
        noWrites();
    }

    @Test
    void malformedStoredSelectionFailsClosedWithoutReplacingItWithEmptyContent() {
        String stored = "{\"treeIds\":[31],\"eventIds\":[";
        website.setSelectionJson(stored);

        error("WEBSITE_STATE_CONFLICT", HttpStatus.CONFLICT, () -> service.selection(1L, 10L));

        assertThat(website.getSelectionJson()).isEqualTo(stored);
        noWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"album", "event"})
    void unavailableMemberResourcesCannotReplaceTheStoredWebsiteSelection(String resource) {
        String stored = "{\"version\":4,\"treeIds\":[],\"eventIds\":[],\"albumIds\":[]}";
        website.setSelectionJson(stored);
        TypedQuery<Long> count = countQuery();
        when(count.getSingleResult()).thenReturn(0L);
        WebsiteSelectionRequest request = new WebsiteSelectionRequest(4, List.of(),
                resource.equals("event") ? List.of(41L) : List.of(),
                resource.equals("album") ? List.of(51L) : List.of(), List.of(), List.of(), List.of());

        error("WEBSITE_INVALID_REQUEST", HttpStatus.BAD_REQUEST, () -> service.updateSelection(1L, 10L, request));

        verify(count).setParameter("id", resource.equals("event") ? 41L : 51L);
        verify(count).setParameter("clanId", 10L);
        if (resource.equals("event")) {
            verify(count).setParameter("status", EventStatus.PUBLISHED);
        }
        assertThat(website.getSelectionJson()).isEqualTo(stored);
        noWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"album", "event"})
    void guestSelectionsCannotIntroduceResourcesOutsideTheMemberSelection(String resource) {
        WebsiteSelectionRequest request = new WebsiteSelectionRequest(4, List.of(), List.of(), List.of(),
                resource.equals("event") ? List.of(41L) : List.of(),
                resource.equals("album") ? List.of(51L) : List.of(), List.of());

        error("WEBSITE_INVALID_REQUEST", HttpStatus.BAD_REQUEST, () -> service.updateSelection(1L, 10L, request));

        assertThat(website.getSelectionJson()).isNull();
        verify(em, never()).createQuery(anyString(), eq(Long.class));
        noWrites();
    }

    @ParameterizedTest
    @ValueSource(strings = {"tree", "album"})
    void memberContentFiltersResourcesThatHaveLeftTheClanWithoutRewritingTheOwnerSelection(String resource) {
        owner.setStatus(UserStatus.ACTIVE);
        website.setIsPublished(true);
        website.setPublishedOwnerId(owner.getId());
        website.setPublishedAt(Instant.parse("2026-12-01T00:00:00Z"));
        website.setPublishedAudienceEpoch(website.getAudienceEpoch());
        String stored = resource.equals("tree")
                ? "{\"version\":4,\"treeIds\":[31,32],\"eventIds\":[],\"albumIds\":[]}"
                : "{\"version\":4,\"treeIds\":[],\"eventIds\":[],\"albumIds\":[31,32]}";
        website.setSelectionJson(stored);
        when(websites.readable(10L, 1L)).thenReturn(Optional.of(website));
        TypedQuery<Long> count = countQuery();
        when(count.getSingleResult()).thenReturn(1L, 0L);

        var result = service.contentSelection(1L, 10L);

        assertThat(resource.equals("tree") ? result.treeIds() : result.albumIds()).containsExactly(31L);
        assertThat(result.eventIds()).isEmpty();
        assertThat(resource.equals("tree") ? result.albumIds() : result.treeIds()).isEmpty();
        assertThat(result.guestTreeIds()).isEmpty();
        assertThat(result.guestAlbumIds()).isEmpty();
        assertThat(website.getSelectionJson()).isEqualTo(stored);
        verify(auth).caller(1L);
        verify(count).setParameter("id", 31L);
        verify(count).setParameter("id", 32L);
        verify(count, times(2)).setParameter("clanId", 10L);
        noWrites();
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(longs = {0, -1})
    void invalidClanIdentifiersNeverReachTheContentRepository(Long clanId) {
        assertThatThrownBy(() -> service.content(1L, clanId)).isInstanceOf(ResourceNotFoundException.class);

        verify(auth).caller(1L);
        verify(websites, never()).readable(any(), any());
        noWrites();
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void aBlankDesiredSlugFallsBackToTheClanNameWhenItsCodeIsAbsent(String code) {
        clan.setCode(code);

        var result = service.suggestSlug(1L, 10L, " ");

        assertThat(result.baseSlug()).isEqualTo("nguyen-synthetic");
        assertThat(result.available()).isTrue();
        assertThat(result.suggestions()).containsExactly("nguyen-synthetic", "nguyen-synthetic-1",
                "nguyen-synthetic-2", "nguyen-synthetic-3");
        noWrites();
    }

    @Test
    void aCodeSuffixThatRecreatesTheBaseSlugDoesNotDuplicateASuggestion() {
        clan.setCode("abc");
        String prefix = "a".repeat(59);
        String base = prefix + "-abc";

        var result = service.suggestSlug(1L, 10L, base);

        assertThat(result.baseSlug()).isEqualTo(base);
        assertThat(result.suggestions()).containsExactly(base, prefix + "-a-1", prefix + "-a-2", prefix + "-a-3")
                .doesNotHaveDuplicates();
        noWrites();
    }

    @Test
    void longClanNamesLeaveRoomForAlternativeSlugSuffixesWithinTheIdentityLimit() {
        clan.setName("a".repeat(255));
        clan.setCode(null);

        var result = service.suggestSlug(1L, 10L, null);

        assertThat(result.baseSlug()).isEqualTo("a".repeat(63));
        assertThat(result.suggestions()).containsExactly("a".repeat(63), "a".repeat(61) + "-1",
                "a".repeat(61) + "-2", "a".repeat(61) + "-3");
        assertThat(result.suggestions()).allSatisfy(slug -> assertThat(slug).hasSize(63).doesNotEndWith("-"));
        noWrites();
    }

    @Test
    void exhaustedSlugCandidatesReturnNoUnavailableSuggestionAndStopAfterFiftyAlternatives() {
        clan.setCode(null);
        when(websites.existsBySlug(anyString())).thenReturn(true);

        var result = service.suggestSlug(1L, 10L, null);

        assertThat(result.baseSlug()).isEqualTo("nguyen-synthetic");
        assertThat(result.available()).isFalse();
        assertThat(result.suggestions()).isEmpty();
        verify(websites, times(51)).existsBySlug(anyString());
        verify(websites).existsBySlug("nguyen-synthetic-50");
        verify(websites, never()).existsBySlug("nguyen-synthetic-51");
        noWrites();
    }

    @SuppressWarnings("unchecked")
    private TypedQuery<Long> countQuery() {
        TypedQuery<Long> query = mock(TypedQuery.class, RETURNS_SELF);
        when(em.createQuery(anyString(), eq(Long.class))).thenReturn(query);
        return query;
    }

    private void assertOriginalMetadata() {
        assertThat(website.getTitle()).isEqualTo("Synthetic title");
        assertThat(website.getDescription()).isEqualTo("Synthetic description");
        assertThat(website.getTheme()).isEqualTo("DEFAULT");
        assertThat(website.getVisibility()).isEqualTo(WebsiteVisibility.PRIVATE);
        assertThat(website.getAudienceEpoch()).isEqualTo(1);
        assertThat(website.getAccessEpoch()).isEqualTo(2);
    }

    private void assertAudit(String action) {
        ArgumentCaptor<AuditLog> recorded = ArgumentCaptor.forClass(AuditLog.class);
        verify(audits).saveAndFlush(recorded.capture());
        AuditLog entry = recorded.getValue();
        assertThat(entry.getActor()).isSameAs(owner);
        assertThat(entry.getAction()).isEqualTo(action);
        assertThat(entry.getEntityType()).isEqualTo("CLAN_WEBSITE");
        assertThat(entry.getEntityId()).isEqualTo(20L);
        assertThat(entry.getDetails()).isEqualTo("{\"version\":4}");
        InOrder order = inOrder(websites, audits);
        order.verify(websites).flush();
        order.verify(audits).saveAndFlush(any());
    }

    private void noWrites() {
        verify(websites, never()).saveAndFlush(any());
        verify(websites, never()).flush();
        verify(audits, never()).saveAndFlush(any());
    }

    private void error(String code, HttpStatus status, Runnable action) {
        assertThatThrownBy(action::run).isInstanceOf(WebsiteException.class).satisfies(error -> {
            WebsiteException business = (WebsiteException) error;
            assertThat(business.getErrorCode()).isEqualTo(code);
            assertThat(business.getHttpStatus()).isEqualTo(status);
        });
    }
}
