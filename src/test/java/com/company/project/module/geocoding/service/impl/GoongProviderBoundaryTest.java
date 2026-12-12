package com.company.project.module.geocoding.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.net.URI;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Provider responses are synthetic; these tests never call the network. */
class GoongProviderBoundaryTest {
    private final RestTemplate client = mock(RestTemplate.class);
    private final ObjectMapper json = new ObjectMapper();
    private final GoongMapsServiceImpl service = new GoongMapsServiceImpl(client, json, "SYNTHETIC_PRIVATE_KEY");

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" ", "null", "[]", "true", "{broken", "{}", "{\"status\":1}", "{\"status\":\" \"}", "{\"status\":\"REQUEST_DENIED\"}"})
    void malformedOrUnsuccessfulProviderEnvelopesAreUnavailableWithoutLeakingTheirBody(String response) {
        reply(response);
        unavailable(() -> service.geocode("Synthetic address"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"timeout", "forbidden", "client"})
    void transportAndProviderAuthenticationFailuresStaySanitizedServiceErrors(String failure) {
        String sensitive = "https://synthetic.invalid/?api_key=SYNTHETIC_PRIVATE_KEY";
        RuntimeException error = switch (failure) {
            case "timeout" -> new ResourceAccessException(sensitive);
            case "forbidden" -> HttpClientErrorException.create(HttpStatus.FORBIDDEN, sensitive, HttpHeaders.EMPTY,
                    sensitive.getBytes(), null);
            default -> new RestClientException(sensitive);
        };
        when(client.getForObject(any(URI.class), eq(String.class))).thenThrow(error);
        unavailable(() -> service.detail("Synthetic place"));
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {" "})
    void missingConfigurationMakesNoProviderRequest(String key) {
        var unconfigured = new GoongMapsServiceImpl(client, json, key);
        assertThatThrownBy(() -> unconfigured.geocode("Synthetic address")).isInstanceOf(BusinessException.class)
                .satisfies(error -> assertThat(((BusinessException) error).getErrorCode()).isEqualTo("GOONG_NOT_CONFIGURED"));
        verify(client, never()).getForObject(any(URI.class), eq(String.class));
    }

    @ParameterizedTest
    @ValueSource(strings = {"NOT_FOUND", "ZERO_RESULTS"})
    void absentPlaceDetailsAreReportedAsMissingInsteadOfInventingCoordinates(String status) {
        reply("{\"status\":\"" + status + "\"}");
        assertThatThrownBy(() -> service.detail("Synthetic place")).isInstanceOf(ResourceNotFoundException.class);
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "[]", "1", "{}", "{\"location\":{\"lat\":0}}", "{\"location\":{\"lat\":\"1\",\"lng\":2}}",
            "{\"location\":{\"lat\":1,\"lng\":false}}", "{\"location\":{\"lat\":90.01,\"lng\":2}}", "{\"location\":{\"lat\":-90.01,\"lng\":2}}",
            "{\"location\":{\"lat\":1,\"lng\":180.01}}", "{\"location\":{\"lat\":1,\"lng\":-180.01}}", "{\"location\":{\"lat\":1e999,\"lng\":2}}"})
    void invalidPlaceObjectsCannotProducePartialOrNonfiniteCoordinates(String result) {
        reply("{\"status\":\"OK\",\"result\":" + result + "}");
        unavailable(() -> service.detail("Synthetic place"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"geometry", "direct"})
    void validCoordinateShapesRetainBoundaryCoordinatesAndOptionalText(String shape) {
        String position = "{\"lat\":-90,\"lng\":180}";
        reply("{\"status\":\"OK\",\"result\":{\"place_id\":\"synthetic\",\"name\":\" \",\"formatted_address\":1,"
                + (shape.equals("geometry") ? "\"geometry\":{\"location\":" + position + "}" : "\"location\":" + position) + "}}");
        var result = service.detail("synthetic");
        assertThat(result.latitude()).isEqualTo(-90);
        assertThat(result.longitude()).isEqualTo(180);
        assertThat(result.name()).isNull();
        assertThat(result.formattedAddress()).isNull();
    }

    @ParameterizedTest
    @ValueSource(strings = {"null", "{}", "1", "[{\"place_id\":\"id\"}]", "[{\"description\":\"description\"}]", "[{\"place_id\":\" \",\"description\":\"text\"}]"})
    void autocompleteRejectsMalformedCollectionsAndIncompleteSuggestions(String predictions) {
        reply("{\"status\":\"OK\",\"predictions\":" + predictions + "}");
        unavailable(() -> service.autocomplete("Synthetic", null, null, 5));
    }

    @ParameterizedTest
    @ValueSource(strings = {"both", "latitude-only", "longitude-only", "neither"})
    void autocompleteOnlyAddsBiasWhenBothCoordinatesAreProvidedAndHonorsTheRequestedLimit(String coordinates) {
        reply("{\"status\":\"OK\",\"predictions\":[{\"place_id\":\"1\",\"description\":\"one\"},{\"place_id\":\"2\",\"description\":\"two\"}]}");
        Double lat = coordinates.equals("both") || coordinates.equals("latitude-only") ? 10.0 : null;
        Double lng = coordinates.equals("both") || coordinates.equals("longitude-only") ? 20.0 : null;
        var result = service.autocomplete("Synthetic & ?", lat, lng, 1);
        assertThat(result).hasSize(1);
        var uri = ArgumentCaptor.forClass(URI.class);
        verify(client).getForObject(uri.capture(), eq(String.class));
        assertThat(uri.getValue().getHost()).isEqualTo("rsapi.goong.io");
        assertThat(uri.getValue().getScheme()).isEqualTo("https");
        assertThat(uri.getValue().getQuery().contains("location=")).isEqualTo(coordinates.equals("both"));
    }

    @Test
    void geocodingStopsAtFiveValidResultsAndDoesNotReadAnExtraMalformedResult() {
        String place = "{\"location\":{\"lat\":0,\"lng\":0}}";
        reply("{\"status\":\"OK\",\"results\":[" + String.join(",", List.of(place, place, place, place, place, "null")) + "]}");
        assertThat(service.geocode("Synthetic address")).hasSize(5);
    }

    @ParameterizedTest
    @ValueSource(strings = {"autocomplete", "geocode", "reverse"})
    void zeroResultsIsAnEmptySuccessfulSearch(String route) {
        reply("{\"status\":\"ZERO_RESULTS\"}");
        var result = switch (route) {
            case "autocomplete" -> service.autocomplete("Synthetic", null, null, 5);
            case "geocode" -> service.geocode("Synthetic address");
            default -> service.reverseGeocode(0, 0);
        };
        assertThat(result).isEmpty();
    }

    private void reply(String response) {
        when(client.getForObject(any(URI.class), eq(String.class))).thenReturn(response);
    }

    private void unavailable(Runnable operation) {
        assertThatThrownBy(operation::run).isInstanceOf(BusinessException.class).satisfies(error -> {
            var business = (BusinessException) error;
            assertThat(business.getErrorCode()).isEqualTo("GOONG_UNAVAILABLE");
            assertThat(business.getHttpStatus()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
            assertThat(business.getMessage()).doesNotContain("SYNTHETIC_PRIVATE_KEY", "api_key", "synthetic.invalid");
        });
    }
}
