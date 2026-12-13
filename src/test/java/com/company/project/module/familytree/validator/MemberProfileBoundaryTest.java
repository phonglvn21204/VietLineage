package com.company.project.module.familytree.validator;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.familytree.dto.request.CreateFamilyMemberRequest;
import com.company.project.module.familytree.dto.request.MemberNameRequest;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.LifeStatus;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MemberProfileBoundaryTest {
    private static final ValidatorFactory FACTORY = Validation.buildDefaultValidatorFactory();
    private final MemberProfileValidator validator = new MemberProfileValidator(FACTORY.getValidator());

    @AfterAll
    static void closeFactory() {
        FACTORY.close();
    }

    private CreateFamilyMemberRequest request() {
        var result = new CreateFamilyMemberRequest();
        result.setFamilyTreeId(1L);
        result.setFullName("Synthetic Person");
        return result;
    }

    private GenealogyDate anniversary() {
        return GenealogyDate.builder().calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.DAY)
                .qualifier(DateQualifier.EXACT).month(2).day(29).build();
    }

    @ParameterizedTest
    @ValueSource(strings = {"KNOWN_YEAR", "NO_DAY_PRECISION", "APPROXIMATE", "ALIVE"})
    void anniversariesRequireAnExactRecurringDayForANonLivingProfile(String scenario) {
        var data = request();
        var date = anniversary();
        switch (scenario) {
            case "KNOWN_YEAR" -> date.setYear(2000);
            case "NO_DAY_PRECISION" -> {
                date.setPrecision(DatePrecision.UNKNOWN);
                date.setMonth(null);
                date.setDay(null);
            }
            case "APPROXIMATE" -> date.setQualifier(DateQualifier.APPROXIMATE);
            case "ALIVE" -> data.setLifeStatus(LifeStatus.ALIVE);
            default -> throw new IllegalArgumentException(scenario);
        }
        data.setDeathAnniversary(date);
        assertThatThrownBy(() -> validator.validate(data)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void legacyDatesAreReconciledAndAnUnknownLifeStatusBecomesDeceased() {
        var data = request();
        data.setDateOfBirth(LocalDate.of(1900, 1, 1));
        data.setDateOfDeath(LocalDate.of(1980, 2, 1));
        data.setDeathAnniversary(anniversary());
        validator.validate(data);
        assertThat(data.getBirthDate().exactSolarDate()).isEqualTo("1900-01-01");
        assertThat(data.getDeathDate().exactSolarDate()).isEqualTo("1980-02-01");
        assertThat(data.getLifeStatus()).isEqualTo(LifeStatus.DECEASED);
        data.setBirthDate(GenealogyDate.exact(LocalDate.of(1900, 1, 2)));
        assertThatThrownBy(() -> validator.validate(data)).isInstanceOf(BadRequestException.class)
                .hasMessage("Legacy and structured dates disagree");
    }

    @ParameterizedTest
    @ValueSource(strings = {"ALIVE_WITH_DEATH", "DEATH_BEFORE_BIRTH", "FUTURE_BIRTH"})
    void knownChronologyContradictionsAreRejected(String scenario) {
        var data = request();
        data.setDateOfBirth(LocalDate.of(1900, 1, 1));
        switch (scenario) {
            case "ALIVE_WITH_DEATH" -> {
                data.setLifeStatus(LifeStatus.ALIVE);
                data.setDateOfDeath(LocalDate.of(1980, 1, 1));
            }
            case "DEATH_BEFORE_BIRTH" -> data.setDateOfDeath(LocalDate.of(1899, 12, 31));
            case "FUTURE_BIRTH" -> data.setDateOfBirth(LocalDate.now(ZoneId.of("Asia/Ho_Chi_Minh")).plusDays(2));
            default -> throw new IllegalArgumentException(scenario);
        }
        assertThatThrownBy(() -> validator.validate(data)).isInstanceOf(BadRequestException.class);
    }

    @Test
    void uncertainDatesDoNotInventAnExactBirthOrAnOrderingContradiction() {
        var data = request();
        data.setBirthDate(GenealogyDate.builder().calendar(GenealogyCalendar.SOLAR).precision(DatePrecision.YEAR)
                .qualifier(DateQualifier.APPROXIMATE).year(1900).build());
        data.setDeathDate(GenealogyDate.exact(LocalDate.of(1899, 1, 1)));
        assertThatCode(() -> validator.validate(data)).doesNotThrowAnyException();
        assertThat(data.getDateOfBirth()).isNull();
        assertThat(data.getBirthDate().getYear()).isEqualTo(1900);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ftp://synthetic.invalid/a", "https://user:synthetic@synthetic.invalid/a", "/relative/avatar", "http://", "https://synthetic.invalid/[bad"})
    void avatarUrlsMustHaveAnHttpHostWithoutEmbeddedCredentials(String url) {
        var data = request();
        data.setAvatarUrl(url);
        assertThatThrownBy(() -> validator.validate(data)).isInstanceOf(BadRequestException.class).hasMessage("Invalid avatar URL");
    }

    @ParameterizedTest
    @ValueSource(strings = {"http://synthetic.invalid/a", "https://synthetic.invalid/a", "", " "})
    void supportedOrAbsentAvatarValuesDoNotChangeTheProfileIdentity(String url) {
        var data = request();
        data.setAvatarUrl(url);
        validator.validate(data);
        assertThat(data.getFullName()).isEqualTo("Synthetic Person");
    }

    private MemberNameRequest name(String value, String type) {
        var name = new MemberNameRequest();
        name.setValue(value);
        name.setNameType(type);
        return name;
    }

    @Test
    void normalizedDuplicateAlternateNamesAreRejectedWithinTheirType() {
        var data = request();
        data.setNames(List.of(name("  Alias  ", "ALIAS"), name("Alias", "ALIAS")));
        assertThatThrownBy(() -> validator.validate(data)).isInstanceOf(BadRequestException.class).hasMessage("Duplicate alternate name");
        data.setNames(List.of(name("Alias", "ALIAS"), name("Alias", "FORMER")));
        assertThatCode(() -> validator.validate(data)).doesNotThrowAnyException();
        data.setNames(Arrays.asList((MemberNameRequest) null));
        assertThatThrownBy(() -> validator.validate(data)).isInstanceOf(BadRequestException.class).hasMessage("Invalid alternate name");
        data.setNames(List.of());
        data.setFullName(" ");
        assertThatThrownBy(() -> validator.validate(data)).isInstanceOf(BadRequestException.class).hasMessage("Invalid member profile");
    }
}
