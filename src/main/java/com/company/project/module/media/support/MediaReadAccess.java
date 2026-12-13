package com.company.project.module.media.support;

import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.support.FamilyTreeAuthorization;
import com.company.project.module.media.entity.MediaAsset;
import com.company.project.module.media.exception.MediaAssetNotFoundException;
import com.company.project.module.media.repository.MediaAssetRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MediaReadAccess {
    private final FamilyTreeAuthorization genealogy;
    private final MediaAuthorization authorization;
    private final MediaAssetRepository assets;

    public void requireMember(FamilyMember member) {
        genealogy.requireMemberRead(member);
        if (member.isErasurePending() || member.isDirectIdentifiersRemoved() || member.getMergedInto() != null) {
            throw new ResourceNotFoundException("FamilyMember", member.getId());
        }
    }

    public boolean owner(Long clanId) {
        return authorization.isOwner(authorization.requireMember(clanId));
    }

    public void requireAsset(MediaAsset asset, Long clanId) {
        if (!assets.isReadable(asset.getId(), owner(clanId))) {
            throw new MediaAssetNotFoundException(asset.getId());
        }
    }
}
