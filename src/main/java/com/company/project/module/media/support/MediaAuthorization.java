package com.company.project.module.media.support;

import com.company.project.common.exception.AccessDeniedException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.entity.ClanMembership;
import com.company.project.module.clan.enums.ClanRoleType;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanMembershipRepository;
import com.company.project.module.clan.repository.ClanRepository;
import com.company.project.module.clan.service.ClanAuthorization;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.user.entity.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaAuthorization {

    private final ClanAuthorization clanAuthorization;
    private final ClanRepository clanRepository;
    private final ClanMembershipRepository clanMembershipRepository;

    public Long callerId() {
        return clanAuthorization.callerId();
    }

    public User caller() {
        return clanAuthorization.caller();
    }

    public Clan requireClan(Long clanId) {
        if (clanId == null || clanId <= 0) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        return clanRepository.findById(clanId)
                .orElseThrow(() -> new ResourceNotFoundException("Clan", clanId));
    }

    public boolean isOwner(Clan clan) {
        return clan.getOwner() != null && callerId().equals(clan.getOwner().getId());
    }

    public Clan requireMember(Long clanId) {
        Clan clan = requireClan(clanId);
        Long currentUserId = callerId();

        boolean isOwner = isOwner(clan);
        boolean isActiveMember = clanMembershipRepository.existsByUserIdAndClanIdAndStatus(
                currentUserId, clanId, MembershipStatus.ACTIVE);

        if (!isOwner && !isActiveMember) {
            throw new ResourceNotFoundException("Clan", clanId);
        }
        return clan;
    }

    public Clan requireAlbumManage(Long clanId) {
        Clan clan = requireClan(clanId);
        Long currentUserId = callerId();

        if (isOwner(clan)) {
            return clan;
        }

        ClanMembership membership = clanMembershipRepository.findByUserIdAndClanId(currentUserId, clanId)
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .orElseThrow(() -> new AccessDeniedException("Active clan membership required to manage albums"));

        if (membership.getRole() != null) {
            ClanRoleType roleCode = membership.getRole().getCode();
            if (roleCode == ClanRoleType.CLAN_ADMINISTRATOR || roleCode == ClanRoleType.CLAN_MANAGER) {
                return clan;
            }
        }

        throw new AccessDeniedException("Only clan owner or managers can manage media albums");
    }

    public void requireAssetManage(MediaAsset asset, Long clanId) {
        Clan clan = requireClan(clanId);
        Long currentUserId = callerId();

        if (asset.getUploader() != null && currentUserId.equals(asset.getUploader().getId())) {
            return;
        }

        if (isOwner(clan)) {
            return;
        }

        ClanMembership membership = clanMembershipRepository.findByUserIdAndClanId(currentUserId, clanId)
                .filter(m -> m.getStatus() == MembershipStatus.ACTIVE)
                .orElse(null);

        if (membership != null && membership.getRole() != null) {
            ClanRoleType roleCode = membership.getRole().getCode();
            if (roleCode == ClanRoleType.CLAN_ADMINISTRATOR) {
                return;
            }
        }

        throw new AccessDeniedException("Only the uploader or clan administrator can modify or delete this media asset");
    }
}
