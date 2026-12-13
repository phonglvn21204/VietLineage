package com.company.project.module.location;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.company.project.common.exception.BadRequestException;
import com.company.project.module.location.dto.request.CreateLocationRequest;
import com.company.project.module.location.dto.request.UpdateLocationRequest;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

class LocationRequestDecisionBoundaryTest {
    private final ObjectMapper json = new ObjectMapper();

    @Test
    void createRejectsMissingNonObjectEmptyAndUnknownFields() throws Exception {
        assertThatThrownBy(() -> CreateLocationRequest.fromJson(null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> CreateLocationRequest.fromJson(json.readTree("[]"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> CreateLocationRequest.fromJson(json.readTree("{}"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> CreateLocationRequest.fromJson(json.readTree("{\"clanId\":1}")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createRejectsWrongTextAndNumberShapes() throws Exception {
        assertThatThrownBy(() -> CreateLocationRequest.fromJson(json.readTree("{\"name\":1}")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> CreateLocationRequest.fromJson(json.readTree("{\"latitude\":\"10.5\"}")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void createPreservesExplicitNullsAndNumericValues() throws Exception {
        var request = CreateLocationRequest.fromJson(json.readTree("""
                {"name":"Shrine","locationType":null,"visibility":"PUBLIC","address":null,
                 "latitude":10.75,"longitude":106.66,"description":"note"}
                """));

        assertThat(request.name()).isEqualTo("Shrine");
        assertThat(request.locationType()).isNull();
        assertThat(request.address()).isNull();
        assertThat(request.latitude()).isEqualTo(10.75);
        assertThat(request.longitude()).isEqualTo(106.66);
        assertThat(request.description()).isEqualTo("note");
    }

    @Test
    void updateRejectsMissingNonObjectEmptyUnknownAndWrongShapes() throws Exception {
        assertThatThrownBy(() -> UpdateLocationRequest.fromJson(null)).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> UpdateLocationRequest.fromJson(json.readTree("1"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> UpdateLocationRequest.fromJson(json.readTree("{}"))).isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> UpdateLocationRequest.fromJson(json.readTree("{\"id\":1}")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> UpdateLocationRequest.fromJson(json.readTree("{\"description\":false}")))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> UpdateLocationRequest.fromJson(json.readTree("{\"longitude\":\"106\"}")))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void updateDistinguishesOmittedFromExplicitNullAndValues() throws Exception {
        var request = UpdateLocationRequest.fromJson(json.readTree("""
                {"name":"New","address":null,"latitude":10.5}
                """));

        assertThat(request.nameProvided()).isTrue();
        assertThat(request.name()).isEqualTo("New");
        assertThat(request.addressProvided()).isTrue();
        assertThat(request.address()).isNull();
        assertThat(request.latitudeProvided()).isTrue();
        assertThat(request.latitude()).isEqualTo(10.5);
        assertThat(request.longitudeProvided()).isFalse();
        assertThat(request.longitude()).isNull();
        assertThat(request.descriptionProvided()).isFalse();
    }
}
