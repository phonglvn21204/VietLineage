package com.company.project.module.geocoding.service.impl;

import com.company.project.common.exception.BusinessException;
import com.company.project.common.exception.ResourceNotFoundException;
import com.company.project.module.geocoding.dto.response.GoongPlaceResponse;
import com.company.project.module.geocoding.dto.response.GoongSuggestionResponse;
import com.company.project.module.geocoding.service.GoongMapsService;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Goong v2, fixed official HTTPS host, finite connect/read timeouts.
 * Goong requires api_key in the query string: NEVER include upstream URL,
 * exception message, response body, request URI or API key in logs/errors.
 */
@Service
public class GoongMapsServiceImpl implements GoongMapsService {
    private static final String GOONG_BASE = "https://rsapi.goong.io";
    private static final int MAX_GEOCODE_RESULTS = 5;

    private final RestTemplate client;
    private final ObjectMapper mapper;
    private final String apiKey;

    public GoongMapsServiceImpl(
            @Qualifier("goongRestTemplate") RestTemplate client,
            ObjectMapper mapper,
            @Value("${GOONG_REST_API_KEY:}") String apiKey) {
        this.client = client;
        this.mapper = mapper;
        this.apiKey = apiKey;
    }

    private static Double number(JsonNode node, String field, int max) {
        JsonNode value = node.path(field);
        if (!value.isNumber()) {
            return null;
        }
        double result = value.doubleValue();
        return Double.isFinite(result) && result >= -max && result <= max ? result : null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node.path(field);
        return value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }

    private static BusinessException upstreamUnavailable() {
        return new BusinessException("GOONG_UNAVAILABLE", "Map lookup temporarily unavailable",
                HttpStatus.SERVICE_UNAVAILABLE);
    }

    @Override
    public List<GoongSuggestionResponse> autocomplete(String input, Double latitude, Double longitude, int limit) {
        UriComponentsBuilder uri = endpoint("/v2/place/autocomplete")
                .queryParam("input", "{keyword}")
                .queryParam("limit", limit)
                .queryParam("more_compound", true);
        if (latitude != null && longitude != null) {
            uri.queryParam("location", latitude + "," + longitude);
        }
        JsonNode root = request(uri, Map.of("keyword", input));
        String status = requireStatus(root);
        if ("ZERO_RESULTS".equals(status)) {
            return List.of();
        }
        requireOk(status);
        JsonNode predictions = root.path("predictions");
        if (!predictions.isArray()) {
            throw upstreamUnavailable();
        }
        List<GoongSuggestionResponse> result = new ArrayList<>();
        for (JsonNode item : predictions) {
            String placeId = text(item, "place_id");
            String description = text(item, "description");
            if (placeId == null || description == null) {
                throw upstreamUnavailable();
            }
            JsonNode formatting = item.path("structured_formatting");
            JsonNode compound = item.path("compound");
            result.add(new GoongSuggestionResponse(placeId, description,
                    text(formatting, "main_text"), text(formatting, "secondary_text"),
                    text(compound, "commune"), text(compound, "district"), text(compound, "province")));
            if (result.size() >= limit) {
                break;
            }
        }
        return List.copyOf(result);
    }

    @Override
    public GoongPlaceResponse detail(String placeId) {
        JsonNode root = request(endpoint("/v2/place/detail")
                .queryParam("place_id", "{placeId}"), Map.of("placeId", placeId));
        String status = requireStatus(root);
        if ("ZERO_RESULTS".equals(status) || "NOT_FOUND".equals(status)) {
            throw new ResourceNotFoundException("Goong place not found");
        }
        requireOk(status);
        JsonNode result = root.path("result");
        if (!result.isObject()) {
            throw upstreamUnavailable();
        }
        return resolve(result);
    }

    @Override
    public List<GoongPlaceResponse> geocode(String address) {
        return geocode(endpoint("/v2/geocode").queryParam("address", "{address}"), Map.of("address", address));
    }

    @Override
    public List<GoongPlaceResponse> reverseGeocode(double latitude, double longitude) {
        return geocode(endpoint("/v2/geocode")
                .queryParam("latlng", latitude + "," + longitude)
                .queryParam("limit", MAX_GEOCODE_RESULTS));
    }

    private List<GoongPlaceResponse> geocode(UriComponentsBuilder uri) {
        return geocode(uri, Map.of());
    }

    private List<GoongPlaceResponse> geocode(UriComponentsBuilder uri, Map<String, ?> vars) {
        JsonNode root = request(uri, vars);
        String status = requireStatus(root);
        if ("ZERO_RESULTS".equals(status)) {
            return List.of();
        }
        requireOk(status);
        JsonNode results = root.path("results");
        if (!results.isArray()) {
            throw upstreamUnavailable();
        }
        List<GoongPlaceResponse> places = new ArrayList<>();
        for (JsonNode item : results) {
            places.add(resolve(item));
            if (places.size() >= MAX_GEOCODE_RESULTS) {
                break;
            }
        }
        return List.copyOf(places);
    }

    /**
     * Only provider-defined path segments (never user-controlled URL or path).
     */
    private UriComponentsBuilder endpoint(String officialPath) {
        return UriComponentsBuilder.fromHttpUrl(GOONG_BASE).path(officialPath);
    }

    private JsonNode request(UriComponentsBuilder builder) {
        return request(builder, Map.of());
    }

    private JsonNode request(UriComponentsBuilder builder, Map<String, ?> variables) {
        if (apiKey == null || apiKey.isBlank()) {
            throw new BusinessException("GOONG_NOT_CONFIGURED",
                    "Map lookup temporarily unavailable", HttpStatus.SERVICE_UNAVAILABLE);
        }
        Map<String, Object> values = new HashMap<>(variables);
        values.put("goongApiKey", apiKey);
        URI uri = builder.queryParam("api_key", "{goongApiKey}")
                .encode().buildAndExpand(values).toUri();
        try {
            String json = client.getForObject(uri, String.class);
            if (json == null || json.isBlank()) {
                throw upstreamUnavailable();
            }
            JsonNode root = mapper.readTree(json);
            if (root == null || !root.isObject()) {
                throw upstreamUnavailable();
            }
            return root;
        } catch (BusinessException ex) {
            throw ex;
        } catch (HttpStatusCodeException ex) {
            // Provider 401/403 are NOT VietLineage JWT failures; do not leak response/URI.
            throw upstreamUnavailable();
        } catch (ResourceAccessException ex) {
            // Usually a timeout / network error; ex.getMessage() may include api_key.
            throw upstreamUnavailable();
        } catch (RestClientException | JsonProcessingException ex) {
            throw upstreamUnavailable();
        }
    }

    private String requireStatus(JsonNode root) {
        String status = text(root, "status");
        if (status == null) {
            throw upstreamUnavailable();
        }
        return status;
    }

    private void requireOk(String status) {
        if (!"OK".equals(status)) {
            throw upstreamUnavailable();
        }
    }

    private GoongPlaceResponse resolve(JsonNode node) {
        if (!node.isObject()) {
            throw upstreamUnavailable();
        }
        // Official Goong responses use geometry.location; also accept location
        // directly for v2 variants without inventing coordinates when absent.
        JsonNode position = node.path("geometry").path("location");
        if (!position.isObject()) {
            position = node.path("location");
        }
        Double latitude = number(position, "lat", 90);
        Double longitude = number(position, "lng", 180);
        if (latitude == null || longitude == null) {
            throw upstreamUnavailable();
        }
        JsonNode compound = node.path("compound");
        return new GoongPlaceResponse(text(node, "place_id"), text(node, "name"),
                text(node, "formatted_address"), text(compound, "commune"),
                text(compound, "district"), text(compound, "province"), latitude, longitude);
    }
}

