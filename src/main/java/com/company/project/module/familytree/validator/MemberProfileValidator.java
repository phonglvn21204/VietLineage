package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.MemberNameRequest;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;

import jakarta.validation.Validator;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Component;

import java.net.URI;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.HashSet;

@Component
@RequiredArgsConstructor
public class MemberProfileValidator {
    private final Validator validator;

    public void validate(CreateFamilyMemberRequest data) {
        if (!validator.validate(data).isEmpty()) {
            throw new BadRequestException("Invalid member profile");
        }
        data.setFullName(VietnameseNameNormalizer.display(data.getFullName()));
        data.setBirthDate(date(data.getBirthDate(), data.getDateOfBirth()));
        data.setDeathDate(date(data.getDeathDate(), data.getDateOfDeath()));
        data.setDateOfBirth(
                data.getBirthDate() == null ? null : data.getBirthDate().exactSolarDate());
        data.setDateOfDeath(
                data.getDeathDate() == null ? null : data.getDeathDate().exactSolarDate());
        if (data.getDeathAnniversary() != null) {
            var date = data.getDeathAnniversary();
            date.validate();
            if (date.getYear() != null
                    || date.getPrecision() != DatePrecision.DAY
                    || date.getMonth() == null
                    || date.getDay() == null
                    || date.getQualifier() != DateQualifier.EXACT) {
                throw new BadRequestException(
                        "Death anniversary requires a recurring day/month without a year");
            }
            if (data.getLifeStatus() == LifeStatus.ALIVE) {
                throw new BadRequestException("ALIVE cannot include a death anniversary");
            }
        }
        if (data.getDeathDate() != null && data.getLifeStatus() == LifeStatus.ALIVE) {
            throw new BadRequestException("ALIVE cannot include a death date");
        }
        if (data.getDeathDate() != null && data.getLifeStatus() == LifeStatus.UNKNOWN) {
            data.setLifeStatus(LifeStatus.DECEASED);
        }
        GenealogyDate birth = data.getBirthDate(), death = data.getDeathDate();
        if (birth != null
                && death != null
                && birth.earliest() != null
                && death.latest() != null
                && birth.earliest().isAfter(death.latest())) {
            throw new BadRequestException("Death precedes birth");
        }
        if (birth != null
                && birth.earliest() != null
                && birth.earliest().isAfter(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")))) {
            throw new BadRequestException("Birth date is in the future");
        }
        HashSet<String> keys = new HashSet<>();
        for (MemberNameRequest name : data.getNames()) {
            if (name == null) {
                throw new BadRequestException("Invalid alternate name");
            }
            name.setValue(VietnameseNameNormalizer.display(name.getValue()));
            if (!keys.add(name.getNameType() + ":" + name.getValue())) {
                throw new BadRequestException("Duplicate alternate name");
            }
        }
        if (data.getAvatarUrl() != null && !data.getAvatarUrl().isBlank()) {
            try {
                URI uri = URI.create(data.getAvatarUrl());
                if (!("https".equalsIgnoreCase(uri.getScheme())
                                || "http".equalsIgnoreCase(uri.getScheme()))
                        || uri.getHost() == null
                        || uri.getUserInfo() != null) {
                    throw new IllegalArgumentException();
                }
            } catch (IllegalArgumentException ex) {
                throw new BadRequestException("Invalid avatar URL");
            }
        }
    }

    private GenealogyDate date(GenealogyDate structured, LocalDate legacy) {
        if (structured == null) {
            structured = GenealogyDate.exact(legacy);
        }
        if (structured != null) {
            structured.validate();
            if (legacy != null && !legacy.equals(structured.exactSolarDate())) {
                throw new BadRequestException("Legacy and structured dates disagree");
            }
        }
        return structured;
    }
}
