package com.company.project.module.familytree.dto.response;

import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Map;

@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class FamilyTreeResponse {
    private Long id;
    private long version;
    private KinshipPolicy kinshipPolicy;
    private KinshipVocabulary kinshipVocabulary;
    private KinshipJuniorAddress kinshipJuniorAddress;
    private Map<KinshipTerm, String> kinshipTermOverrides;
    private AnniversaryLeapPolicy anniversaryLeapPolicy;
    private AnniversaryDay30Policy anniversaryDay30Policy;
    private Long clanId;
    private String name;
    private String description;
    private String avatarUrl;
}
