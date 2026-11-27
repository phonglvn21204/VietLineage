package com.company.project.module.profileshare.service;

import com.company.project.module.profileshare.dto.request.ProfileShareRequest;
import com.company.project.module.profileshare.dto.response.ProfileShareResponse;
import com.company.project.module.profileshare.dto.response.PublicProfileResponse;

public interface ProfileShareService {
    ProfileShareResponse memberSettings(Long treeId, Long memberId);
    ProfileShareResponse shareMember(Long treeId, Long memberId, ProfileShareRequest request);
    ProfileShareResponse revokeMember(Long treeId, Long memberId, Long version);
    ProfileShareResponse selfSettings();
    ProfileShareResponse shareSelf(ProfileShareRequest request);
    ProfileShareResponse revokeSelf(Long version);
    PublicProfileResponse resolve(String token);
}
