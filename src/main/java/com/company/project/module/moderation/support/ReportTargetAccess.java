package com.company.project.module.moderation.support;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyRelationship;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.MemberAccountLink;
import com.company.project.module.familytree.enums.AccountLinkStatus;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.RelationshipStatus;
import com.company.project.module.familytree.repository.MemberAccountLinkRepository;
import com.company.project.module.moderation.dto.request.ReportTargetRequest;
import com.company.project.module.moderation.enums.ReportActorKind;
import com.company.project.module.moderation.enums.ReportTargetType;
import com.company.project.module.moderation.exception.ReportException;
import com.company.project.module.moderation.model.ReportActorEvidence;
import com.company.project.module.moderation.model.ReportScope;
import com.company.project.module.moderation.model.ReportTargetSnapshot;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.website.entity.ClanWebsite;
import com.company.project.module.website.entity.Post;
import com.company.project.module.website.enums.PostStatus;
import com.company.project.module.website.repository.ClanWebsiteRepository;
import com.company.project.module.website.repository.PostRepository;
import jakarta.persistence.EntityManager;
import jakarta.persistence.LockModeType;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

@Component
@RequiredArgsConstructor
public class ReportTargetAccess {
    private final ClanAuthorization principals;
    private final ClanMembershipRepository memberships;
    private final ClanWebsiteRepository websites;
    private final PostRepository posts;
    private final MemberAccountLinkRepository links;
    private final EntityManager em;

    public User caller(Long userId) {
        if (!principals.callerId().equals(userId)) {
            throw new UnauthorizedException("Valid access token required");
        }
        User user = em.find(User.class, userId, LockModeType.PESSIMISTIC_READ);
        if (user == null) {
            throw new UnauthorizedException("Active user required");
        }
        em.refresh(user);
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new UnauthorizedException("Active user required");
        }
        return user;
    }

    public Clan owner(Long userId, Long clanId) {
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_READ);
        if (clan == null) {
            throw ReportException.forbidden();
        }
        em.refresh(clan);
        if (clan.getOwner() == null || !userId.equals(clan.getOwner().getId())) {
            throw ReportException.forbidden();
        }
        return clan;
    }

    public Clan reviewerReader(Long userId, Long clanId) {
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_READ);
        if (clan == null) {
            throw ReportException.forbidden();
        }
        em.refresh(clan);
        if (clan.getOwner() == null) {
            throw ReportException.forbidden();
        }
        if (userId.equals(clan.getOwner().getId())) {
            return clan;
        }
        ClanMembership membership = memberships.findByUserIdAndClanId(userId, clanId)
                .orElseThrow(ReportException::forbidden);
        em.lock(membership, LockModeType.PESSIMISTIC_READ);
        em.refresh(membership);
        if (membership.getStatus() != MembershipStatus.ACTIVE || membership.getRole() == null
                || membership.getRole().getCode() != ClanRoleType.CLAN_MANAGER) {
            throw ReportException.forbidden();
        }
        return clan;
    }

    public ReportTargetSnapshot resolve(Long userId, Long clanId, ReportTargetRequest selector) {
        return resolve(userId, clanId, selector, null);
    }

    public ReportTargetSnapshot current(Long userId, ReportScope scope) {
        if (scope.liveClanId() == null || !scope.liveClanId().equals(scope.clanId())) {
            return null;
        }
        ReportTargetType type = ReportTargetType.valueOf(scope.targetType());
        if (switch (type) {
            case CLAN_WEBSITE -> scope.liveWebsiteId() == null;
            case POST -> scope.liveWebsiteId() == null || scope.livePostId() == null;
            case FAMILY_MEMBER -> scope.liveTreeId() == null || scope.liveMemberId() == null;
            case FAMILY_RELATIONSHIP -> scope.liveTreeId() == null || scope.liveRelationshipId() == null;
        }) {
            return null;
        }
        ReportTargetRequest selector = new ReportTargetRequest(type, scope.liveTreeId(), scope.liveMemberId(),
                scope.liveRelationshipId(), null);
        try {
            ReportTargetSnapshot target = resolve(userId, scope.liveClanId(), selector, scope.livePostId());
            if (!target.id().equals(scope.targetId()) || !Objects.equals(target.treeId(), scope.liveTreeId())
                    || !Objects.equals(target.websiteId(), scope.liveWebsiteId())) {
                return null;
            }
            return target;
        } catch (ReportException error) {
            if ("RESOURCE_NOT_FOUND".equals(error.getErrorCode())) {
                return null;
            }
            throw error;
        }
    }

    // Caller -> clan -> membership -> tree OR website -> post. Report is locked by the service last.
    private ReportTargetSnapshot resolve(Long userId, Long clanId, ReportTargetRequest selector, Long persistedPostId) {
        Clan clan = em.find(Clan.class, clanId, LockModeType.PESSIMISTIC_READ);
        if (clan == null) {
            throw ReportException.notFound();
        }
        em.refresh(clan);
        if (clan.getOwner() == null) {
            throw ReportException.notFound();
        }
        boolean owner = userId.equals(clan.getOwner().getId());
        if (!owner) {
            ClanMembership membership = memberships.findByUserIdAndClanId(userId, clanId).orElseThrow(ReportException::notFound);
            em.lock(membership, LockModeType.PESSIMISTIC_READ);
            em.refresh(membership);
            if (membership.getStatus() != MembershipStatus.ACTIVE) {
                throw ReportException.notFound();
            }
        }
        List<ReportActorEvidence> actors = new ArrayList<>();
        if (selector.type() == ReportTargetType.CLAN_WEBSITE || selector.type() == ReportTargetType.POST) {
            Long websiteId = websites.lockId(clanId).orElseThrow(ReportException::notFound);
            ClanWebsite website = em.find(ClanWebsite.class, websiteId);
            em.refresh(website);
            if (!owner && websites.readable(clanId, userId).isEmpty()) {
                throw ReportException.notFound();
            }
            if (selector.type() == ReportTargetType.CLAN_WEBSITE) {
                observed(actors, website.getPublishedOwnerId(), ReportActorKind.PUBLISHER, "CLAN_WEBSITE", websiteId, website.getVersion());
                return snapshot(clan, selector, websiteId, null, websiteId, website.getVersion(), actors);
            }
            Long postId = persistedPostId;
            if (postId == null) {
                postId = em.createQuery("select p.id from Post p where p.website.id=:website and p.slug=:slug", Long.class)
                        .setParameter("website", websiteId).setParameter("slug", selector.postSlug())
                        .getResultList().stream().findFirst().orElseThrow(ReportException::notFound);
            }
            posts.lockId(postId, websiteId).orElseThrow(ReportException::notFound);
            Post post = em.find(Post.class, postId);
            em.refresh(post);
            if (post.getStatus() == PostStatus.DELETED || post.getStatus() == null
                    || !owner && posts.readableDetail(clanId, userId, post.getSlug()).isEmpty()) {
                throw ReportException.notFound();
            }
            observed(actors, post.getAuthor().getId(), ReportActorKind.CREATOR, "POST", postId, post.getVersion());
            observed(actors, post.getPublishedOwnerId(), ReportActorKind.PUBLISHER, "POST", postId, post.getVersion());
            observed(actors, website.getPublishedOwnerId(), ReportActorKind.PUBLISHER, "CLAN_WEBSITE", websiteId, website.getVersion());
            return snapshot(clan, new ReportTargetRequest(ReportTargetType.POST, null, null, null, post.getSlug()),
                    postId, null, websiteId, post.getVersion(), actors);
        }
        Long treeId = em.createQuery("select t.id from FamilyTree t where t.id=:tree and t.clan.id=:clan", Long.class)
                .setParameter("tree", selector.treeId()).setParameter("clan", clanId)
                .getResultList().stream().findFirst().orElseThrow(ReportException::notFound);
        FamilyTree tree = em.find(FamilyTree.class, treeId, LockModeType.PESSIMISTIC_WRITE);
        if (tree == null) {
            throw ReportException.notFound();
        }
        em.refresh(tree);
        if (!tree.getClan().getId().equals(clanId)) {
            throw ReportException.notFound();
        }
        if (selector.type() == ReportTargetType.FAMILY_MEMBER) {
            FamilyMember member = member(selector.memberId(), tree.getId(), owner, actors);
            return snapshot(clan, selector, member.getId(), tree.getId(), null, member.getVersion(), actors);
        }
        FamilyRelationship edge = em.find(FamilyRelationship.class, selector.relationshipId());
        if (edge == null) {
            throw ReportException.notFound();
        }
        em.refresh(edge);
        if (edge.getFamilyTree() == null || !edge.getFamilyTree().getId().equals(tree.getId())
                || !owner && (edge.getVisibility() != GenealogyVisibility.MEMBERS_ONLY || edge.getStatus() != RelationshipStatus.ACCEPTED)) {
            throw ReportException.notFound();
        }
        member(edge.getFromMember().getId(), tree.getId(), owner, actors);
        member(edge.getToMember().getId(), tree.getId(), owner, actors);
        return snapshot(clan, selector, edge.getId(), tree.getId(), null, edge.getVersion(), actors);
    }

    private FamilyMember member(Long id, Long treeId, boolean owner, List<ReportActorEvidence> actors) {
        FamilyMember member = em.find(FamilyMember.class, id);
        if (member == null) {
            throw ReportException.notFound();
        }
        em.refresh(member);
        if (!member.getFamilyTree().getId().equals(treeId) || member.isArchived() || member.getMergedInto() != null
                || member.isErasurePending() || member.isDirectIdentifiersRemoved()
                || !owner && member.getVisibility() != GenealogyVisibility.MEMBERS_ONLY) {
            throw ReportException.notFound();
        }
        for (MemberAccountLink link : links.findByMemberIdAndStatus(id, AccountLinkStatus.CONFIRMED)) {
            em.refresh(link);
            if (link.getStatus() == AccountLinkStatus.CONFIRMED && link.getConfirmedAt() != null
                    && link.getFamilyTree().getId().equals(treeId) && link.getConfirmedMember() != null
                    && link.getConfirmedMember().getId().equals(id) && link.getConfirmedUser() != null
                    && link.getConfirmedUser().getId().equals(link.getTargetUser().getId())) {
                observed(actors, link.getConfirmedUser().getId(), ReportActorKind.CONFIRMED_SUBJECT,
                        "MEMBER_ACCOUNT_LINK", link.getId(), link.getVersion());
            }
        }
        return member;
    }

    private ReportTargetSnapshot snapshot(Clan clan, ReportTargetRequest selector, Long id, Long treeId,
            Long websiteId, long version, List<ReportActorEvidence> actors) {
        User owner = clan.getOwner();
        em.refresh(owner);
        return new ReportTargetSnapshot(selector.type(), id, clan.getId(), owner.getId(), owner.getStatus() == UserStatus.ACTIVE,
                treeId, websiteId, version, selector, actors);
    }

    private void observed(List<ReportActorEvidence> actors, Long actor, ReportActorKind kind, String source, Long id, long version) {
        if (actor != null) {
            actors.add(new ReportActorEvidence(actor, kind, source, id, version, "report-observed-v1"));
        }
    }
}
