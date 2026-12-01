package com.company.project.module.clan;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.company.project.module.clan.entity.Clan;
import com.company.project.module.clan.enums.MembershipStatus;
import com.company.project.module.clan.repository.ClanCommitteeTermRepository;
import com.company.project.module.clan.repository.ClanCommitteeMembershipRepository;
import com.company.project.module.familytree.GenealogyTestFixture;
import com.company.project.module.familytree.entity.FamilyMember;
import com.company.project.module.familytree.entity.FamilyTree;
import com.company.project.module.familytree.enums.GenealogyVisibility;
import com.company.project.module.user.entity.User;
import java.time.LocalDate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;

@SpringBootTest
@AutoConfigureMockMvc
class CommitteeTermApiIntegrationTest extends GenealogyTestFixture {
    @Autowired ClanCommitteeTermRepository terms;
    @Autowired ClanCommitteeMembershipRepository appointments;

    private User owner;
    private User successor;
    private User outsider;
    private Clan clan;
    private FamilyMember person;

    @BeforeEach
    void setup() {
        owner = newUser();
        successor = newUser();
        outsider = newUser();
        clan = newClan(owner);
        membership(successor, clan, MembershipStatus.ACTIVE);
        FamilyTree tree = newTree(clan);
        person = newMember(tree, "Người đứng đầu");
    }

    @Test
    void ownerCanCreateAppointActivateAndTransferWithoutLosingTerm() throws Exception {
        String path = "/api/v1/clans/" + clan.getId() + "/committee-terms";
        var created = mvc.perform(post(path).header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(new java.util.HashMap<>(java.util.Map.of(
                        "termName", "Khóa hiện tại", "termStartDate", LocalDate.now().minusDays(2).toString(),
                        "termEndDate", LocalDate.now().plusYears(2).toString())))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.status").value("DRAFT"))
                .andReturn();
        Long termId = json.readTree(created.getResponse().getContentAsString()).at("/data/id").longValue();
        String termPath = path + "/" + termId;
        mvc.perform(post(termPath + "/activate").header("Authorization", bearer(owner)))
                .andExpect(status().isConflict());
        mvc.perform(post(termPath + "/appointments").header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of(
                        "familyMemberId", person.getId(), "position", "CLAN_HEAD",
                        "startDate", LocalDate.now().minusDays(2).toString()))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.appointments[0].fullName").value("Người đứng đầu"));
        mvc.perform(post(termPath + "/activate").header("Authorization", bearer(owner)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("CURRENT"));
        mvc.perform(post("/api/v1/clans/" + clan.getId() + "/transfer-ownership")
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("newOwnerUserId", successor.getId()))))
                .andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", bearer(successor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].status").value("CURRENT"));
        mvc.perform(post(termPath + "/close").header("Authorization", bearer(owner))
                .param("endDate", LocalDate.now().toString())).andExpect(status().isForbidden());
        mvc.perform(post(termPath + "/close").header("Authorization", bearer(successor))
                .param("endDate", LocalDate.now().toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.status").value("PAST"));
        assertThat(terms.findById(termId).orElseThrow().getStatus().name()).isEqualTo("PAST");
    }

    @Test
    void outsiderCannotReadOrWriteAndCrossClanPersonIsRejected() throws Exception {
        String path = "/api/v1/clans/" + clan.getId() + "/committee-terms";
        mvc.perform(get(path).header("Authorization", bearer(outsider))).andExpect(status().isForbidden());
        mvc.perform(post(path).header("Authorization", bearer(outsider))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("termName", "A",
                        "termStartDate", LocalDate.now().toString(),
                        "termEndDate", LocalDate.now().plusYears(1).toString()))))
                .andExpect(status().isForbidden());
        var created = mvc.perform(post(path).header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("termName", "A",
                        "termStartDate", LocalDate.now().toString(),
                        "termEndDate", LocalDate.now().plusYears(1).toString()))))
                .andExpect(status().isCreated()).andReturn();
        Long termId = json.readTree(created.getResponse().getContentAsString()).at("/data/id").longValue();
        mvc.perform(post(path + "/" + termId + "/appointments")
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("familyMemberId", person.getId(),
                        "userId", successor.getId(), "position", "CLAN_HEAD",
                        "startDate", LocalDate.now().toString()))))
                .andExpect(status().isBadRequest());
        FamilyMember other = newMember(newTree(newClan(outsider)), "Clan khác");
        mvc.perform(post(path + "/" + termId + "/appointments")
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("familyMemberId", other.getId(),
                        "position", "CLAN_HEAD", "startDate", LocalDate.now().toString()))))
                .andExpect(status().isNotFound());
    }

    @Test
    void memberCannotSeeDraftOrRestrictedAppointment() throws Exception {
        String path = "/api/v1/clans/" + clan.getId() + "/committee-terms";
        var created = mvc.perform(post(path).header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("termName", "Khóa riêng",
                        "termStartDate", LocalDate.now().minusDays(1).toString(),
                        "termEndDate", LocalDate.now().plusYears(1).toString()))))
                .andExpect(status().isCreated()).andReturn();
        Long termId = json.readTree(created.getResponse().getContentAsString()).at("/data/id").longValue();
        mvc.perform(get(path).header("Authorization", bearer(successor)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.length()").value(0));
        person.setVisibility(GenealogyVisibility.RESTRICTED);
        members.saveAndFlush(person);
        mvc.perform(post(path + "/" + termId + "/appointments")
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("familyMemberId", person.getId(),
                        "position", "CLAN_HEAD", "startDate", LocalDate.now().minusDays(1).toString()))))
                .andExpect(status().isCreated());
        mvc.perform(post(path + "/" + termId + "/activate").header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        mvc.perform(get(path).header("Authorization", bearer(successor)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].appointments.length()").value(0));
    }

    @Test
    void ownerCanRemoveOnlyDraftAppointmentWithoutDeletingMember() throws Exception {
        String path = "/api/v1/clans/" + clan.getId() + "/committee-terms";
        var created = mvc.perform(post(path).header("Authorization", bearer(owner))
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("termName", "Khóa kế tiếp",
                        "termStartDate", LocalDate.now().toString(),
                        "termEndDate", LocalDate.now().plusYears(1).toString()))))
                .andExpect(status().isCreated()).andReturn();
        Long termId = json.readTree(created.getResponse().getContentAsString()).at("/data/id").longValue();
        String termPath = path + "/" + termId;
        var assigned = mvc.perform(post(termPath + "/appointments")
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("familyMemberId", person.getId(),
                        "position", "CLAN_HEAD", "startDate", LocalDate.now().toString()))))
                .andExpect(status().isCreated()).andReturn();
        Long appointmentId = json.readTree(assigned.getResponse().getContentAsString())
                .at("/data/appointments/0/id").longValue();
        String removePath = termPath + "/appointments/" + appointmentId;
        mvc.perform(delete(removePath).header("Authorization", bearer(successor)))
                .andExpect(status().isForbidden());
        mvc.perform(delete(removePath).header("Authorization", bearer(owner)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.data.appointments.length()").value(0));
        assertThat(appointments.findById(appointmentId)).isEmpty();
        assertThat(members.findById(person.getId())).isPresent();
        mvc.perform(delete(removePath).header("Authorization", bearer(owner)))
                .andExpect(status().isNotFound());

        var reassigned = mvc.perform(post(termPath + "/appointments")
                .header("Authorization", bearer(owner)).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(java.util.Map.of("familyMemberId", person.getId(),
                        "position", "CLAN_HEAD", "startDate", LocalDate.now().toString()))))
                .andExpect(status().isCreated()).andReturn();
        Long activeAppointmentId = json.readTree(reassigned.getResponse().getContentAsString())
                .at("/data/appointments/0/id").longValue();
        mvc.perform(post(termPath + "/activate").header("Authorization", bearer(owner)))
                .andExpect(status().isOk());
        mvc.perform(delete(termPath + "/appointments/" + activeAppointmentId)
                .header("Authorization", bearer(owner))).andExpect(status().isConflict());
        assertThat(appointments.findById(activeAppointmentId)).isPresent();
    }
}
