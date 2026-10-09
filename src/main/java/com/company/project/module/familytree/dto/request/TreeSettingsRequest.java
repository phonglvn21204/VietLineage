package com.company.project.module.familytree.dto.request;

import com.company.project.module.familytree.enums.AnniversaryDay30Policy;
import com.company.project.module.familytree.enums.AnniversaryLeapPolicy;
import com.company.project.module.familytree.enums.KinshipJuniorAddress;
import com.company.project.module.familytree.enums.KinshipPolicy;
import com.company.project.module.familytree.enums.KinshipTerm;
import com.company.project.module.familytree.enums.KinshipVocabulary;
import com.fasterxml.jackson.annotation.JsonAnySetter;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.databind.JsonNode;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import lombok.AccessLevel;
import lombok.Data;
import lombok.Setter;

import java.util.EnumMap;
import java.util.Map;

@Data
public class TreeSettingsRequest {
    @NotNull
    @Min(0)
    private Long expectedVersion;

    private KinshipPolicy kinshipPolicy;

    @Setter(AccessLevel.NONE)
    private KinshipVocabulary kinshipVocabulary;

    @Setter(AccessLevel.NONE)
    private KinshipJuniorAddress kinshipJuniorAddress;

    @Setter(AccessLevel.NONE)
    @Size(max = 16)
    private Map<KinshipTerm, @NotBlank @Size(max = 40) @Pattern(regexp = "[^\\p{Cc}<>]*") String>
            kinshipTermOverrides;

    private AnniversaryLeapPolicy anniversaryLeapPolicy;
    private AnniversaryDay30Policy anniversaryDay30Policy;

    @JsonSetter(value = "kinshipVocabulary", nulls = Nulls.FAIL)
    public void readKinshipVocabulary(JsonNode value) {
        kinshipVocabulary = KinshipVocabulary.valueOf(text(value));
    }

    @JsonSetter(value = "kinshipJuniorAddress", nulls = Nulls.FAIL)
    public void readKinshipJuniorAddress(JsonNode value) {
        kinshipJuniorAddress = KinshipJuniorAddress.valueOf(text(value));
    }

    @JsonSetter(value = "kinshipTermOverrides", nulls = Nulls.FAIL)
    public void readKinshipTermOverrides(JsonNode value) {
        if (value == null || !value.isObject()) {
            throw new IllegalArgumentException("Overrides must be an object");
        }
        var overrides = new EnumMap<KinshipTerm, String>(KinshipTerm.class);
        value.fields()
                .forEachRemaining(
                        entry ->
                                overrides.put(
                                        KinshipTerm.valueOf(entry.getKey()),
                                        text(entry.getValue())));
        kinshipTermOverrides = overrides;
    }

    private static String text(JsonNode value) {
        if (value == null || !value.isTextual()) {
            throw new IllegalArgumentException("Settings value must be a string");
        }
        return value.textValue();
    }

    @JsonIgnore
    @AssertTrue(message = "Provide a settings change")
    public boolean isChangePresent() {
        return kinshipPolicy != null
                || kinshipVocabulary != null
                || kinshipJuniorAddress != null
                || kinshipTermOverrides != null
                || anniversaryLeapPolicy != null
                || anniversaryDay30Policy != null;
    }

    @JsonAnySetter
    public void unknown(String name, Object value) {
        throw new IllegalArgumentException("Unsupported settings field");
    }
}
