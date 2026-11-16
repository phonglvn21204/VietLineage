package com.company.project.module.donation.controller;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.common.response.ApiResponse;
import com.company.project.common.response.PageResponse;
import com.company.project.module.donation.dto.request.DonationListRequest;
import com.company.project.module.donation.dto.response.SePayBankEventResponse;
import com.company.project.module.donation.exception.DonationException;
import com.company.project.module.donation.service.SePayDonationService;
import com.company.project.module.donation.support.DonationHttpInput;
import com.company.project.module.donation.support.DonationJsonInput;
import com.company.project.module.donation.support.SePayBankHubProperties;
import com.company.project.module.donation.validator.SePayIpnValidator;
import com.company.project.module.donation.validator.SePayCallbackBody;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class SePayDonationController {
    private final SePayDonationService service;
    private final SePayIpnValidator ipn;
    private final SePayBankHubProperties properties;
    private final DonationHttpInput http;
    private final DonationJsonInput json;
    private final SePayCallbackBody bodyReader;

    @PostMapping(value = "/integrations/sepay/ipn", consumes = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Boolean> ipn(@RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, HttpServletRequest request) {
        if (!properties.isEnabled()) {
            throw DonationException.sepayUnavailable();
        }
        var values = headers.get(HttpHeaders.AUTHORIZATION);
        if (values == null || values.size() != 1 || properties.getIpnApiKey() == null
                || properties.getIpnApiKey().isBlank() || !MessageDigest.isEqual(
                ("Apikey " + properties.getIpnApiKey()).getBytes(StandardCharsets.UTF_8),
                values.get(0).getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthorizedException("Invalid bank notification authentication");
        }
        http.mutation(headers, query);
        Long id = service.receive(ipn.parse(bodyReader.read(request)));
        // Only durable admission determines acknowledgement. Processing has its own rollback and retry boundary.
        service.process(id);
        return Map.of("success", true);
    }

    @GetMapping("/clans/{clanId}/donation-bank-transactions")
    public ApiResponse<PageResponse<SePayBankEventResponse>> list(@AuthenticationPrincipal Long caller,
            @PathVariable Long clanId, @RequestParam MultiValueMap<String, String> query) {
        DonationListRequest page = DonationListRequest.fromQuery(query, false);
        return ApiResponse.success(service.list(caller, clanId, page.page(), page.size()));
    }

    @PostMapping(value = "/clans/{clanId}/donation-bank-transactions/{id}/review", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ApiResponse<SePayBankEventResponse> review(@AuthenticationPrincipal Long caller,
            @PathVariable Long clanId, @PathVariable Long id, @RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, @RequestBody String raw) {
        http.mutation(headers, query);
        var body = json.read(raw, Set.of("expectedVersion", "donationId", "decision", "reason"));
        return ApiResponse.success(service.review(caller, clanId, id, DonationJsonInput.version(body, "expectedVersion"),
                DonationJsonInput.id(body, "donationId"), DonationJsonInput.text(body, "decision", 16, true),
                DonationJsonInput.text(body, "reason", 2000, true)));
    }
}
