package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.Gender;
import com.company.project.module.familytree.enums.GraphDirection;
import com.company.project.module.familytree.enums.KinshipMode;
import com.company.project.module.familytree.enums.LifeStatus;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import lombok.Getter;
import lombok.Setter;

import org.springframework.format.annotation.DateTimeFormat;

import java.time.LocalDate;

@Getter
@Setter
public class MemberSearchRequest {
    private Long treeId;

    @NotNull
    @Size(max = 255)
    private String q = "";

    @Min(0)
    private int page = 0;

    @Min(1)
    @Max(100)
    private int size = 20;

    private Gender gender;
    private LifeStatus lifeStatus;

    @Size(max = 255)
    private String hometown;

    @Min(1)
    @Max(9999)
    private Integer birthYearFrom;

    @Min(1)
    @Max(9999)
    private Integer birthYearTo;

    private boolean includeArchived;
    private Long referenceMemberId;
    private GraphDirection direction;

    @Pattern(
            regexp =
                    "PARENT|CHILD|FULL_SIBLINGS|HALF_SIBLINGS|SHARED_PARENT|COUSINS|UNCLE_AUNT|NEPHEW_NIECE|ANCESTOR|DESCENDANT|SPOUSE|PARTNER|GUARDIAN|FOSTER_CARE")
    private String relationType;

    private Long rootMemberId;

    @Min(0)
    @Max(40)
    private Integer generationFrom;

    @Min(0)
    @Max(40)
    private Integer generationTo;

    @NotNull private KinshipMode mode = KinshipMode.BLOOD;

    @DateTimeFormat(iso = DateTimeFormat.ISO.DATE)
    private LocalDate asOf;

    @Min(1)
    @Max(40)
    private int maxDepth = 20;
}
