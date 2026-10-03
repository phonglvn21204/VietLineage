package com.company.project.module.geocoding.controller;

import com.company.project.common.security.JwtTokenProvider;
import com.company.project.module.geocoding.dto.response.GoongPlaceResponse;
import com.company.project.module.geocoding.dto.response.GoongSuggestionResponse;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.company.project.module.user.entity.User;
import com.company.project.module.user.enums.UserStatus;
import com.company.project.module.user.repository.UserRepository;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Security chain is real; Goong is mocked: no key and no billable requests. */
@SpringBootTest
@AutoConfigureMockMvc
class GoongMapsControllerTest {
    @Autowired private MockMvc mvc;
    @Autowired private UserRepository users;
    @Autowired private JwtTokenProvider tokens;
    @MockBean private GoongMapsService goong;

    private String jwt;

    @BeforeEach
    void setUp() {
        User user = users.saveAndFlush(User.builder()
                .email("goong-test-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused")
                .fullName("Map Tester")
                .emailVerified(true)
                .status(UserStatus.ACTIVE)
                .build());
        jwt = "Bearer " + tokens.generateAccessToken(user.getId());
    }

    @Test
    void noJwtOrRefreshTokenReturns401() throws Exception {
        mvc.perform(get("/api/v1/maps/geocode").param("address", "Hue"))
                .andExpect(status().isUnauthorized());
        User another = users.saveAndFlush(User.builder()
                .email("goong-refresh-" + UUID.randomUUID() + "@example.com")
                .passwordHash("unused").emailVerified(true).status(UserStatus.ACTIVE).build());
        mvc.perform(get("/api/v1/maps/geocode").param("address", "Hue")
                        .header("Authorization", "Bearer " + tokens.generateRefreshToken(another.getId())))
                .andExpect(status().isUnauthorized());
        verify(goong, never()).geocode(any());
    }

    @Test
    void autocompleteDelegatesAndWrapsAllowlistedDtos() throws Exception {
        when(goong.autocomplete(eq("Nhà thờ"), isNull(), isNull(), eq(5))).thenReturn(List.of(
                new GoongSuggestionResponse("id/abc==", "Nhà thờ, Huế", "Nhà thờ",
                        "Huế", null, null, "Huế")));
        mvc.perform(get("/api/v1/maps/places/autocomplete")
                        .header("Authorization", jwt).param("input", " Nhà thờ "))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].placeId").value("id/abc=="))
                .andExpect(jsonPath("$.data[0].province").value("Huế"));
    }

    @Test
    void detailUsesQueryParamSoSlashPlaceIdsAreSafe() throws Exception {
        when(goong.detail("id/abc==")).thenReturn(new GoongPlaceResponse(
                "id/abc==", "Từ đường", "Huế", null, null, "Huế", 16.46, 107.59));
        mvc.perform(get("/api/v1/maps/places/detail")
                        .header("Authorization", jwt).param("placeId", "id/abc=="))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.latitude").value(16.46));
    }

    @Test
    void reverseRejectsMissingOrNonfiniteCoordinateBeforeGoongCall() throws Exception {
        mvc.perform(get("/api/v1/maps/reverse-geocode")
                        .header("Authorization", jwt))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/maps/reverse-geocode")
                        .header("Authorization", jwt)
                        .param("latitude", "NaN").param("longitude", "107.59"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/maps/reverse-geocode")
                        .header("Authorization", jwt)
                        .param("latitude", "16.4").param("longitude", "181"))
                .andExpect(status().isBadRequest());
        verify(goong, never()).reverseGeocode(org.mockito.ArgumentMatchers.anyDouble(),
                org.mockito.ArgumentMatchers.anyDouble());
    }

    @Test
    void autocompleteRejectsOversizedLimitAndMissingCoordinatePair() throws Exception {
        mvc.perform(get("/api/v1/maps/places/autocomplete")
                        .header("Authorization", jwt))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/maps/places/autocomplete")
                        .header("Authorization", jwt)
                        .param("input", "Nha tho").param("limit", "1000"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/maps/places/autocomplete")
                        .header("Authorization", jwt)
                        .param("input", "Nha tho").param("latitude", "16.4"))
                .andExpect(status().isBadRequest());
        verify(goong, never()).autocomplete(any(), any(), any(), anyInt());
    }

    @Test
    void forwardGeocodeDelegatesCorrectly() throws Exception {
        when(goong.geocode("Huế")).thenReturn(List.of(new GoongPlaceResponse(
                "foo", "Từ đường", "Huế", null, null, "Huế", 16.46, 107.59)));
        mvc.perform(get("/api/v1/maps/geocode")
                        .header("Authorization", jwt).param("address", "Huế"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].longitude").value(107.59));
        verify(goong).geocode("Huế");
    }
}

