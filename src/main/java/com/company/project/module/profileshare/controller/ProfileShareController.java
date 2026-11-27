package com.company.project.module.profileshare.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.profileshare.dto.response.ProfileShareResponse;
import com.company.project.module.profileshare.dto.response.PublicProfileResponse;
import com.company.project.module.profileshare.service.ProfileShareService;
import com.company.project.module.profileshare.validator.ProfileShareInput;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class ProfileShareController {
    private static final String MEMBER = "/api/v1/family-trees/{treeId}/members/{memberId}/profile-share";
    private static final String SELF = "/api/v1/users/me/profile-share";
    private final ProfileShareService service;

    @GetMapping(MEMBER)
    public ApiResponse<ProfileShareResponse> member(@PathVariable Long treeId, @PathVariable Long memberId) {
        return ApiResponse.success(service.memberSettings(treeId, memberId));
    }

    @PostMapping(value = MEMBER, consumes = "application/json")
    public ApiResponse<ProfileShareResponse> shareMember(@PathVariable Long treeId, @PathVariable Long memberId,
            @RequestBody String body) {
        return ApiResponse.success(service.shareMember(treeId, memberId, ProfileShareInput.parse(ProfileShareInput.body(body), true)));
    }

    @PostMapping(value = MEMBER + "/revoke", consumes = "application/json")
    public ApiResponse<ProfileShareResponse> revokeMember(@PathVariable Long treeId, @PathVariable Long memberId,
            @RequestBody String body) {
        return ApiResponse.success(service.revokeMember(treeId, memberId, ProfileShareInput.revokeVersion(ProfileShareInput.body(body))));
    }

    @GetMapping(SELF)
    public ApiResponse<ProfileShareResponse> self() {
        return ApiResponse.success(service.selfSettings());
    }

    @PostMapping(value = SELF, consumes = "application/json")
    public ApiResponse<ProfileShareResponse> shareSelf(@RequestBody String body) {
        return ApiResponse.success(service.shareSelf(ProfileShareInput.parse(ProfileShareInput.body(body), false)));
    }

    @PostMapping(value = SELF + "/revoke", consumes = "application/json")
    public ApiResponse<ProfileShareResponse> revokeSelf(@RequestBody String body) {
        return ApiResponse.success(service.revokeSelf(ProfileShareInput.revokeVersion(ProfileShareInput.body(body))));
    }

    @GetMapping("/api/v1/public/profiles/{token}")
    public ApiResponse<PublicProfileResponse> publicProfile(@PathVariable String token) {
        return ApiResponse.success(service.resolve(token));
    }
}
