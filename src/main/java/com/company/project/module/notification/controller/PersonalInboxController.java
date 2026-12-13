package com.company.project.module.notification.controller;

import com.company.project.common.response.ApiResponse;
import com.company.project.module.notification.dto.response.PersonalInboxResponse;
import com.company.project.module.notification.service.PersonalInboxService;
import com.company.project.module.notification.exception.NotificationException;
import com.company.project.module.notification.validator.PersonalInboxInput;
import com.fasterxml.jackson.databind.JsonNode;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.util.MultiValueMap;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/notifications/inbox")
public class PersonalInboxController {
    private final PersonalInboxService service;

    @GetMapping
    public ApiResponse<PersonalInboxResponse> inbox(@AuthenticationPrincipal Long caller,
            @RequestParam MultiValueMap<String, String> query) {
        return ApiResponse.success(service.inbox(caller, PersonalInboxInput.parse(query)));
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void read(@AuthenticationPrincipal Long caller, @PathVariable Long id,
            @RequestParam MultiValueMap<String, String> query, @RequestBody(required = false) JsonNode body) {
        if (!query.isEmpty() || body != null) {
            throw NotificationException.invalidRequest();
        }
        service.read(caller, id);
    }
}
