package com.company.project.module.profileshare.mapper;

import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.profileshare.dto.response.PublicProfileResponse;
import com.company.project.module.profileshare.dto.response.PublicProfileResponse.SharedDate;
import com.company.project.module.profileshare.entity.ProfileShare;
import org.springframework.stereotype.Component;
import java.net.URI;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

@Component
public class ProfileShareMapper {
    public Set<String> fields(ProfileShare share) {
        return new TreeSet<>(Arrays.asList(share.getSelectedFields().split(",")));
    }

    public PublicProfileResponse publicProfile(ProfileShare share) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (String field : fields(share)) {
            Object value;
            if (share.getMember() != null) {
                var member = share.getMember();
                value = switch (field) {
                    case "fullName" -> member.getFullName();
                    case "avatarUrl" -> safeImage(member.getAvatarUrl());
                    case "gender" -> member.getGender();
                    case "birthDate" -> date(member.getBirthDate(), member.getDateOfBirth());
                    case "deathDate" -> date(member.getDeathDate(), member.getDateOfDeath());
                    case "hometown" -> member.getHometown();
                    case "biography" -> member.getBiography();
                    default -> null;
                };
            } else {
                value = switch (field) {
                    case "fullName" -> share.getUser().getFullName();
                    case "avatarUrl" -> safeImage(share.getUser().getAvatarUrl());
                    default -> null;
                };
            }
            if (value != null) {
                values.put(field, value);
            }
        }
        return new PublicProfileResponse(share.getMember() == null ? "USER" : "MEMBER", values);
    }

    private SharedDate date(GenealogyDate value, LocalDate legacy) {
        var date = value == null ? GenealogyDate.exact(legacy) : value;
        if (date == null) {
            return null;
        }
        return new SharedDate(date.getCalendar().name(), date.getPrecision().name(), date.getQualifier().name(),
                date.getYear(), date.getMonth(), date.getDay(), date.getLeapMonth(), date.getRangeStart(), date.getRangeEnd());
    }

    private String safeImage(String value) {
        if (value == null) {
            return null;
        }
        try {
            URI uri = URI.create(value);
            if (("https".equalsIgnoreCase(uri.getScheme()) || "http".equalsIgnoreCase(uri.getScheme()))
                    && uri.getHost() != null && uri.getUserInfo() == null && uri.getRawQuery() == null
                    && uri.getRawFragment() == null) {
                return value;
            }
        } catch (IllegalArgumentException ignored) {
            // Legacy malformed or signed URLs must not become public credentials.
        }
        return null;
    }
}
