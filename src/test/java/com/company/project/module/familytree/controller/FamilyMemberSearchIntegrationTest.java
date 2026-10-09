package com.company.project.module.familytree.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.entity.GenealogyDate;
import com.company.project.module.familytree.entity.MemberName;
import com.company.project.module.familytree.enums.DatePrecision;
import com.company.project.module.familytree.enums.DateQualifier;
import com.company.project.module.familytree.enums.GenealogyCalendar;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.familytree.enums.LifeStatus;
import com.company.project.module.familytree.repository.MemberNameRepository;
import com.company.project.module.familytree.support.VietnameseNameNormalizer;
import com.company.project.module.user.entity.User;
import com.fasterxml.jackson.databind.JsonNode;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

import java.text.Normalizer;

@SpringBootTest
@AutoConfigureMockMvc
class FamilyMemberSearchIntegrationTest extends GenealogyTestFixture {
    @Autowired MemberNameRepository names;
    private User owner, reader;
    private FamilyTree tree;

    @BeforeEach
    void setup() {
        owner = newUser();
        reader = newUser();
        var clan = newClan(owner);
        tree = newTree(clan);
        membership(reader, clan, MembershipStatus.ACTIVE);
    }

    @Test
    void diacriticsDAndUnicodeFormsMatchWithoutChangingDisplay() throws Exception {
        var member = newMember(tree, "Đỗ Thị Ánh");
        var result = search("do thi anh", reader);
        assertThat(result.at("/data/content/0/id").longValue()).isEqualTo(member.getId());
        assertThat(result.at("/data/content/0/fullName").textValue()).isEqualTo("Đỗ Thị Ánh");
        result = search(Normalizer.normalize("Đỗ Thị Ánh", Normalizer.Form.NFD), reader);
        assertThat(result.at("/data/content/0/matchedBy").textValue()).isEqualTo("FULL_NAME_EXACT");
    }

    @Test
    void globalRankPrecedesPagination() throws Exception {
        var token = newMember(tree, "Nguyễn Văn An");
        var alias = newMember(tree, "Bình");
        alias(alias, "An", GenealogyVisibility.MEMBERS_ONLY);
        var normalized = newMember(tree, "Ân");
        var exact = newMember(tree, "An");
        long[] expected = {exact.getId(), normalized.getId(), alias.getId(), token.getId()};
        for (int page = 0; page < 4; page++) {
            mvc.perform(
                            get(route())
                                    .header("Authorization", bearer(reader))
                                    .param("q", "An")
                                    .param("size", "1")
                                    .param("page", Integer.toString(page)))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.totalElements").value(4))
                    .andExpect(jsonPath("$.data.content[0].id").value(expected[page]));
        }
    }

    @Test
    void multipleAliasesCountOneMemberAndNeverCombineDifferentAliases() throws Exception {
        var member = newMember(tree, "Bình");
        alias(member, "Dũng Minh", GenealogyVisibility.MEMBERS_ONLY);
        alias(member, "Dũng Hà", GenealogyVisibility.MEMBERS_ONLY);
        assertThat(search("dung", reader).at("/data/totalElements").longValue()).isEqualTo(1);
        assertThat(search("minh ha", reader).at("/data/totalElements").longValue()).isZero();
    }

    @Test
    void privateMembersAliasesAndOtherTreesNeverAffectCounts() throws Exception {
        var publicMember = newMember(tree, "An");
        alias(publicMember, "Bí mật", GenealogyVisibility.RESTRICTED);
        var privateMember = newMember(tree, "Bí mật khác");
        privateMember.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(privateMember);
        newMember(newTree(newClan(reader)), "Bí mật bên ngoài");
        assertThat(search("bi mat", reader).at("/data/totalElements").longValue()).isZero();
        assertThat(search("bi mat", owner).at("/data/totalElements").longValue()).isEqualTo(2);
        mvc.perform(
                        get("/api/v1/family-trees/{id}/members/suggestions", tree.getId())
                                .header("Authorization", bearer(reader))
                                .param("q", "bi mat"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
    }

    @Test
    void literalWildcardAndQuotesCannotTurnIntoSqlPatterns() throws Exception {
        newMember(tree, "An");
        newMember(tree, "Tên % đặc biệt");
        newMember(tree, "Tên _ riêng");
        assertThat(search("%", reader).at("/data/totalElements").longValue()).isEqualTo(1);
        assertThat(search("_", reader).at("/data/totalElements").longValue()).isEqualTo(1);
        assertThat(search("' OR 1=1", reader).at("/data/totalElements").longValue()).isZero();
    }

    @Test
    void scalarFiltersRespectRecordedPartialYearsAndHometown() throws Exception {
        var a = newMember(tree, "An");
        a.setLifeStatus(LifeStatus.DECEASED);
        a.setHometown("Thừa Thiên Huế");
        a.setBirthDate(
                GenealogyDate.builder()
                        .calendar(GenealogyCalendar.SOLAR)
                        .precision(DatePrecision.YEAR)
                        .qualifier(DateQualifier.EXACT)
                        .year(1900)
                        .build());
        members.saveAndFlush(a);
        newMember(tree, "An trẻ");
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("q", "an")
                                .param("hometown", "hue")
                                .param("birthYearFrom", "1890")
                                .param("birthYearTo", "1910")
                                .param("lifeStatus", "DECEASED"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].birthYear").value(1900));
    }

    @Test
    void noArbitraryUserOrBiographyInSearchSummary() throws Exception {
        var a = newMember(tree, "An");
        a.setBiography("chi tiết riêng");
        members.saveAndFlush(a);
        mvc.perform(get(route()).header("Authorization", bearer(reader)).param("q", "an"))
                .andExpect(jsonPath("$.data.content[0].biography").doesNotExist())
                .andExpect(jsonPath("$.data.content[0].userId").doesNotExist());
    }

    @Test
    void archivedProfilesRequireOwnerAndExplicitOptIn() throws Exception {
        var a = newMember(tree, "An");
        a.setArchived(true);
        members.saveAndFlush(a);
        assertThat(search("", owner).at("/data/totalElements").longValue()).isZero();
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("includeArchived", "true"))
                .andExpect(status().isForbidden());
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(owner))
                                .param("includeArchived", "true"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1));
    }

    @Test
    void unknownFiltersAndInvalidRangesHaveExplicitClientErrors() throws Exception {
        mvc.perform(get(route()).header("Authorization", bearer(reader)).param("branchId", "1"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(route()).header("Authorization", bearer(reader)).param("gender", "INVALID"))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("birthYearFrom", "2000")
                                .param("birthYearTo", "1900"))
                .andExpect(status().isBadRequest());
        mvc.perform(get(route()).header("Authorization", bearer(reader)).param("size", "101"))
                .andExpect(status().isBadRequest());
        mvc.perform(
                        get(route())
                                .header("Authorization", bearer(reader))
                                .param("page", "2147483647"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void missingJwtAndOutsiderDeniedAndOneCharacterStillSearchable() throws Exception {
        newMember(tree, "Đ");
        assertThat(search("d", reader).at("/data/totalElements").longValue()).isEqualTo(1);
        mvc.perform(get(route())).andExpect(status().isUnauthorized());
        mvc.perform(get(route()).header("Authorization", bearer(newUser())))
                .andExpect(status().isNotFound());
    }

    private String route() {
        return "/api/v1/family-trees/" + tree.getId() + "/members/search";
    }

    private JsonNode search(String q, User caller) throws Exception {
        return json.readTree(
                mvc.perform(get(route()).header("Authorization", bearer(caller)).param("q", q))
                        .andExpect(status().isOk())
                        .andReturn()
                        .getResponse()
                        .getContentAsByteArray());
    }

    private void alias(FamilyMember member, String value, GenealogyVisibility visibility) {
        names.saveAndFlush(
                MemberName.builder()
                        .member(member)
                        .value(value)
                        .normalizedValue(VietnameseNameNormalizer.search(value))
                        .visibility(visibility)
                        .build());
    }
}
