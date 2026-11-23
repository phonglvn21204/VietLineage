package com.company.project.module.subscription.controller;

import com.company.project.common.exception.UnauthorizedException;
import com.company.project.module.subscription.validator.SubscriptionSePayWebhookValidator;
import com.company.project.common.integration.sepay.SePayCallbackReader;
import com.company.project.module.subscription.exception.SubscriptionException;
import com.company.project.module.subscription.service.SubscriptionSePayService;
import com.company.project.module.subscription.support.SubscriptionSePayGateway;
import jakarta.servlet.http.HttpServletRequest;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class SubscriptionSePayController {
    private final SubscriptionSePayGateway gateway;
    private final SubscriptionSePayWebhookValidator protocol;
    private final SePayCallbackReader reader;
    private final SubscriptionSePayService service;

    @PostMapping(value = "/api/v1/subscriptions/payments/sepay/ipn", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<Map<String, Boolean>> ipn(@RequestHeader HttpHeaders headers,
            @RequestParam MultiValueMap<String, String> query, HttpServletRequest request) {
        gateway.requireAvailable();
        var authorization = headers.get(HttpHeaders.AUTHORIZATION);
        if (authorization == null || authorization.size() != 1 || !MessageDigest.isEqual(
                ("Apikey " + gateway.getIpnApiKey()).getBytes(StandardCharsets.UTF_8),
                authorization.get(0).getBytes(StandardCharsets.UTF_8))) {
            throw new UnauthorizedException("Invalid bank notification authentication");
        }
        if (!query.isEmpty()) {
            throw SubscriptionException.invalid();
        }
        Long id = service.receive(protocol.parse(reader.read(request)));
        service.process(id);
        return ResponseEntity.ok().header("Cache-Control", "no-store").body(Map.of("success", true));
    }
}
