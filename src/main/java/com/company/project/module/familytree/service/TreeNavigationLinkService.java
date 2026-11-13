package com.company.project.module.familytree.service;

import com.company.project.module.familytree.dto.response.TreeNavigationLinkResponse;
import java.util.List;

public interface TreeNavigationLinkService {
    TreeNavigationLinkResponse invite(Long clanId, Long sourceMemberId, String label, int expiresInDays);
    TreeNavigationLinkResponse preview(String code);
    TreeNavigationLinkResponse accept(Long clanId, String code, Long targetTreeId, Long targetFocusMemberId);
    List<TreeNavigationLinkResponse> links(Long treeId, List<Long> memberIds);
    List<TreeNavigationLinkResponse> received(Long clanId);
    void revoke(Long clanId, Long linkId);
}
