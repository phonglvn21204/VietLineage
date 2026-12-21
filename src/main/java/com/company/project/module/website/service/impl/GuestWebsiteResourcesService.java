package com.company.project.module.website.service.impl;

import com.company.project.common.response.PageResponse;
import com.company.project.module.event.enums.EventStatus;
import com.company.project.module.event.support.EventValidation;
import com.company.project.module.familytree.dto.response.FamilyGraphResponse;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.mapper.FamilyGraphMapper;
import com.company.project.module.familytree.model.FamilyGraphSnapshot;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.enums.MediaType;
import com.company.project.module.media.repository.MediaAlbumRepository;
import com.company.project.module.media.repository.MediaAssetRepository;
import com.company.project.module.storage.service.StorageService;
import com.company.project.module.website.dto.response.GuestWebsiteResources;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.service.WebsiteSharingService;
import com.company.project.module.website.service.WebsiteGuestResourcesService;
import com.company.project.module.website.support.WebsiteAuthorization;
import com.company.project.module.profileshare.support.GuestProfileToken;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.persistence.EntityManager;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.annotation.Isolation;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
class GuestWebsiteResourcesService implements WebsiteGuestResourcesService {
    private static final ObjectMapper JSON = new ObjectMapper();
    private final WebsiteSharingService sharing;
    private final ClanWebsiteRepository websites;
    private final MediaAlbumRepository albums;
    private final MediaAssetRepository assets;
    private final StorageService storage;
    private final EntityManager em;
    private final FamilyGraphMapper graphMapper;
    private final GuestProfileToken guestProfileToken;

    @Override
    public List<GuestWebsiteResources.Event> events(String slug, String token) {
        ClanWebsite website = readable(slug, token);
        List<GuestWebsiteResources.Event> result = new ArrayList<>();
        for (Long id : selected(website, "guestEventIds")) {
            em.createQuery("select e from Event e where e.id=:id and e.clan.id=:clanId and e.branch is null and e.status=:status",
                    com.company.project.module.event.entity.Event.class)
                    .setParameter("id", id).setParameter("clanId", website.getClan().getId())
                    .setParameter("status", EventStatus.PUBLISHED).getResultStream().findFirst()
                    .ifPresent(e -> result.add(new GuestWebsiteResources.Event(e.getId(), e.getName(), e.getDescription(),
                            e.getType().name(), e.getStartTime(), e.getEndTime(), EventValidation.TIME_ZONE)));
        }
        return result;
    }

    @Override
    public List<GuestWebsiteResources.Album> albums(String slug, String token) {
        ClanWebsite website = readable(slug, token);
        List<GuestWebsiteResources.Album> result = new ArrayList<>();
        for (Long id : selected(website, "guestAlbumIds")) {
            albums.findByIdAndClanId(id, website.getClan().getId())
                    .ifPresent(a -> result.add(new GuestWebsiteResources.Album(a.getId(), a.getName(), a.getDescription())));
        }
        return result;
    }

    @Override
    public GuestWebsiteResources.AlbumDetail album(String slug, String token, Long albumId, int page) {
        if (page < 0 || page > 10000) throw WebsiteAuthorization.notFound();
        ClanWebsite website = readable(slug, token);
        if (!selected(website, "guestAlbumIds").contains(albumId)) throw WebsiteAuthorization.notFound();
        var album = albums.findByIdAndClanId(albumId, website.getClan().getId())
                .orElseThrow(WebsiteAuthorization::notFound);
        var images = assets.findReadable(website.getClan().getId(), albumId, MediaType.IMAGE, null, false, PageRequest.of(page, 24))
                .map(this::image);
        return new GuestWebsiteResources.AlbumDetail(album.getId(), album.getName(), album.getDescription(),
                PageResponse.from(images));
    }

    @Override
    public List<GuestWebsiteResources.Tree> trees(String slug, String token) {
        ClanWebsite website = readable(slug, token);
        List<GuestWebsiteResources.Tree> result = new ArrayList<>();
        for (Long id : selected(website, "guestTreeIds")) {
            FamilyTree tree = em.find(FamilyTree.class, id);
            if (tree != null && tree.getClan().getId().equals(website.getClan().getId())) {
                result.add(new GuestWebsiteResources.Tree(tree.getId(), tree.getName()));
            }
        }
        return result;
    }

    @Override
    public FamilyGraphResponse treeGraph(String slug, String token, Long treeId) {
        ClanWebsite website = readable(slug, token);
        guestTree(website, treeId);
        List<FamilyMember> members = visibleMembers(treeId, 1001);
        boolean nodeLimit = members.size() > 1000;
        if (nodeLimit) members = members.subList(0, 1000);
        Set<Long> ids = members.stream().map(FamilyMember::getId).collect(Collectors.toSet());
        List<FamilyRelationship> edges = ids.isEmpty() ? List.of() : em.createQuery(
                "select r from FamilyRelationship r where r.familyTree.id=:treeId and r.status=:status "
                        + "and r.visibility=:visibility and r.fromMember.id in :ids and r.toMember.id in :ids order by r.id",
                FamilyRelationship.class)
                .setParameter("treeId", treeId).setParameter("status", RelationshipStatus.ACCEPTED)
                .setParameter("visibility", GenealogyVisibility.MEMBERS_ONLY).setParameter("ids", ids)
                .setMaxResults(4001).getResultList();
        boolean limited = nodeLimit || edges.size() > 4000;
        FamilyTree tree = em.find(FamilyTree.class, treeId);
        return new FamilyGraphResponse(treeId, tree.getVersion(), null, GraphDirection.FAMILY, 0,
                members.stream().map(FamilyGraphSnapshot.Node::from).map(graphMapper::toNode).toList(),
                edges.stream().limit(4000).map(FamilyGraphSnapshot.Edge::from).map(graphMapper::toEdge).toList(),
                limited, limited, limited ? "LIMIT_REACHED" : "SCOPE_COMPLETE");
    }

    @Override
    public GuestWebsiteResources.Member treeMember(String slug, String token, Long treeId, Long memberId) {
        ClanWebsite website = readable(slug, token);
        guestTree(website, treeId);
        FamilyMember member = em.find(FamilyMember.class, memberId);
        if (member == null || !member.getFamilyTree().getId().equals(treeId) || !visible(member)) {
            throw WebsiteAuthorization.notFound();
        }
        return new GuestWebsiteResources.Member(member.getId(), member.getFullName(), member.getGender(),
                member.getLifeStatus(), member.getBirthDate(), member.getDeathDate(), member.getDeathAnniversary(),
                member.getDateOfBirth(), member.getDateOfDeath(), member.getBiography(),
                member.getHometown(), member.getAvatarUrl(), member.getGenerationLevel(),
                member.getNames().stream().filter(n -> n.getVisibility() == GenealogyVisibility.MEMBERS_ONLY)
                        .map(n -> n.getValue()).toList(),
                "/shared/profiles/" + guestProfileToken.issue(treeId, memberId, website.getAudienceEpoch()));
    }

    private FamilyTree guestTree(ClanWebsite website, Long treeId) {
        if (!selected(website, "guestTreeIds").contains(treeId)) throw WebsiteAuthorization.notFound();
        FamilyTree tree = em.find(FamilyTree.class, treeId);
        if (tree == null || !tree.getClan().getId().equals(website.getClan().getId())) {
            throw WebsiteAuthorization.notFound();
        }
        return tree;
    }

    private List<FamilyMember> visibleMembers(Long treeId, int limit) {
        return em.createQuery("select m from FamilyMember m where m.familyTree.id=:treeId "
                + "and m.visibility=:visibility and m.archived=false and m.erasurePending=false "
                + "and m.directIdentifiersRemoved=false and m.mergedInto is null order by m.id", FamilyMember.class)
                .setParameter("treeId", treeId).setParameter("visibility", GenealogyVisibility.MEMBERS_ONLY)
                .setMaxResults(limit).getResultList();
    }

    private boolean visible(FamilyMember member) {
        return member.getVisibility() == GenealogyVisibility.MEMBERS_ONLY && !member.isArchived()
                && !member.isErasurePending() && !member.isDirectIdentifiersRemoved()
                && member.getMergedInto() == null;
    }

    private GuestWebsiteResources.Image image(MediaAsset asset) {
        var signed = storage.mediaAssetDownload(asset.getFileUrl(), asset.getUploader() == null ? null : asset.getUploader().getId());
        return new GuestWebsiteResources.Image(asset.getId(), asset.getCaption(), signed == null ? null : signed.url());
    }

    private ClanWebsite readable(String slug, String token) {
        sharing.site(slug, token);
        return websites.findBySlug(slug).orElseThrow(WebsiteAuthorization::notFound);
    }

    private List<Long> selected(ClanWebsite website, String field) {
        if (website.getSelectionJson() == null) return List.of();
        try {
            JsonNode node = JSON.readTree(website.getSelectionJson()).path(field);
            if (!node.isArray()) return List.of();
            List<Long> ids = new ArrayList<>();
            node.forEach(value -> { if (value.isIntegralNumber() && value.longValue() > 0) ids.add(value.longValue()); });
            return ids;
        } catch (Exception ex) {
            throw WebsiteAuthorization.notFound();
        }
    }
}
