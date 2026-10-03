package com.company.project.module.geocoding.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.geocoding.dto.response.GoongPlaceResponse;
import com.company.project.module.geocoding.dto.response.GoongSuggestionResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/** No network / no paid Goong calls / no real key in test suite. */
class GoongMapsServiceImplTest {
    private static final String KEY = "dummy-service-test-key";
    private MockRestServiceServer server;
    private GoongMapsServiceImpl service;

    @BeforeEach
    void setUp() {
        RestTemplate rest = new RestTemplate();
        server = MockRestServiceServer.bindTo(rest).build();
        service = new GoongMapsServiceImpl(rest, new ObjectMapper(), KEY);
    }

    @Test
    void autocompleteUsesOfficialV2PathAndKeepsPlaceIdAndCompound() {
        String id = "ABC/def==.encoded";
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/place/autocomplete")))
                .andExpect(method(GET))
                .andExpect(request -> {
                    String query = URLDecoder.decode(request.getURI().getRawQuery(), StandardCharsets.UTF_8);
                    assertThat(request.getURI().getHost()).isEqualTo("rsapi.goong.io");
                    assertThat(query).contains("input=Nhà thờ", "location=16.46,107.59",
                            "limit=5", "api_key=" + KEY);
                })
                .andRespond(withSuccess("""
                        {"status":"OK","predictions":[{"place_id":"ABC/def==.encoded",
                         "description":"Nhà thờ họ, Huế","structured_formatting":
                         {"main_text":"Nhà thờ họ","secondary_text":"Huế"},
                         "compound":{"commune":"An Cựu","province":"Huế"}}]}
                        """, MediaType.APPLICATION_JSON));
        List<GoongSuggestionResponse> result = service.autocomplete("Nhà thờ", 16.46, 107.59, 5);
        assertThat(result).hasSize(1);
        assertThat(result.get(0).placeId()).isEqualTo(id);
        assertThat(result.get(0).commune()).isEqualTo("An Cựu");
        server.verify();
    }

    @Test
    void placeDetailIdWithSlashAndEqualsIsQueryEncodedAndCoordsAreNotZeroed() {
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/place/detail")))
                .andExpect(request -> {
                    String raw = request.getURI().getRawQuery();
                    assertThat(request.getURI().getPath()).isEqualTo("/v2/place/detail");
                    assertThat(URLDecoder.decode(raw, StandardCharsets.UTF_8))
                            .contains("place_id=abc/def==", "api_key=" + KEY);
                })
                .andRespond(withSuccess("""
                        {"status":"OK","result":{"place_id":"abc/def==",
                          "name":"Từ đường","formatted_address":"Huế",
                          "geometry":{"location":{"lat":16.4637,"lng":107.5909}},
                          "compound":{"commune":"An Cựu","province":"Huế"}}}
                        """, MediaType.APPLICATION_JSON));
        GoongPlaceResponse place = service.detail("abc/def==");
        assertThat(place.latitude()).isEqualTo(16.4637);
        assertThat(place.longitude()).isEqualTo(107.5909);
        assertThat(place.placeId()).isEqualTo("abc/def==");
        server.verify();
    }

    @Test
    void geocodeReturnsMaxFiveAndNoUnfilteredUpstreamFields() {
        String one = """
                {"place_id":"one","name":"Nhà thờ","formatted_address":"Huế",
                 "geometry":{"location":{"lat":16.46,"lng":107.59}},
                 "internal_secret":"never forwarded"}
                """;
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/geocode")))
                .andExpect(request -> assertThat(URLDecoder.decode(request.getURI().getRawQuery(), StandardCharsets.UTF_8))
                        .contains("address=Huế", "api_key=" + KEY))
                .andRespond(withSuccess("{\"status\":\"OK\",\"results\":[" +
                        String.join(",", java.util.Collections.nCopies(6, one)) + "]}", MediaType.APPLICATION_JSON));
        assertThat(service.geocode("Huế")).hasSize(5);
        server.verify();
    }

    @Test
    void reverseGeocodeUsesV2LatLngParameter() {
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/geocode")))
                .andExpect(request -> assertThat(URLDecoder.decode(request.getURI().getRawQuery(), StandardCharsets.UTF_8))
                        .contains("latlng=16.46,107.59", "limit=5"))
                .andRespond(withSuccess("{\"status\":\"ZERO_RESULTS\"}", MediaType.APPLICATION_JSON));
        assertThat(service.reverseGeocode(16.46, 107.59)).isEmpty();
        server.verify();
    }

    @Test
    void zeroResultsInAutocompleteIsEmptyNotError() {
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/place/autocomplete")))
                .andRespond(withSuccess("{\"status\":\"ZERO_RESULTS\"}", MediaType.APPLICATION_JSON));
        assertThat(service.autocomplete("xyz", null, null, 5)).isEmpty();
        server.verify();
    }

    @Test
    void notFoundPlaceReturns404() {
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/place/detail")))
                .andRespond(withSuccess("{\"status\":\"NOT_FOUND\"}", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> service.detail("unknown"))
                .isInstanceOf(ResourceNotFoundException.class)
                .extracting("httpStatus").isEqualTo(HttpStatus.NOT_FOUND);
        server.verify();
    }

    @Test
    void malformedProviderCoordinatesFailSafeWithoutInventingZeroZero() {
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/place/detail")))
                .andRespond(withSuccess("""
                        {"status":"OK","result":{"name":"bad","geometry":{"location":{"lat":91,"lng":108}}}}
                        """, MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> service.detail("bad"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Map lookup temporarily unavailable");
        server.verify();
    }

    @Test
    void provider401DoesNotBecomeJwt401AndDoesNotLeakKeyOrUrl() {
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/place/detail")))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED));
        assertThatThrownBy(() -> service.detail("any"))
                .isInstanceOf(BusinessException.class)
                .hasMessageNotContaining(KEY)
                .hasMessageNotContaining("rsapi.goong.io")
                .extracting("httpStatus").isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        server.verify();
    }

    @Test
    void malformedProviderJsonFailsSanitized() {
        server.expect(requestTo(org.hamcrest.Matchers.containsString("/v2/geocode")))
                .andRespond(withSuccess("not json", MediaType.APPLICATION_JSON));
        assertThatThrownBy(() -> service.geocode("Hue"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("Map lookup temporarily unavailable");
        server.verify();
    }

    @Test
    void blankKeyFailsBeforeAnyUpstreamRequest() {
        RestTemplate rest = new RestTemplate();
        MockRestServiceServer isolated = MockRestServiceServer.bindTo(rest).build();
        GoongMapsServiceImpl noKey = new GoongMapsServiceImpl(rest, new ObjectMapper(), "  ");
        assertThatThrownBy(() -> noKey.geocode("Hue"))
                .isInstanceOf(BusinessException.class)
                .extracting("httpStatus").isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        isolated.verify();
    }
}

