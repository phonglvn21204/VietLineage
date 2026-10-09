package com.company.project.module.familytree.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.repository.MemberNameRepository;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;

import java.time.LocalDate;

@SpringBootTest
@AutoConfigureMockMvc
class GenealogyModelIntegrationTest extends GenealogyTestFixture {
    @Autowired MemberNameRepository names;

    @Test
    void alternateNameTableActuallyExistsAndPersists() {
        var tree = newTree(newClan(newUser()));
        var member = newMember(tree, "Đỗ An");
        var name =
                names.saveAndFlush(
                        MemberName.builder()
                                .member(member)
                                .value("An")
                                .normalizedValue("an")
                                .build());
        assertThat(names.findById(name.getId())).isPresent();
    }

    @Test
    void dateEmbeddingsDoNotOverwriteEachOther() {
        var tree = newTree(newClan(newUser()));
        var member = newMember(tree, "An");
        member.setBirthDate(GenealogyDate.exact(LocalDate.of(1900, 1, 1)));
        member.setDeathDate(GenealogyDate.exact(LocalDate.of(1980, 2, 3)));
        members.saveAndFlush(member);
        var loaded = members.findById(member.getId()).orElseThrow();
        assertThat(loaded.getBirthDate().exactSolarDate()).isEqualTo("1900-01-01");
        assertThat(loaded.getDeathDate().exactSolarDate()).isEqualTo("1980-02-03");
    }
}
