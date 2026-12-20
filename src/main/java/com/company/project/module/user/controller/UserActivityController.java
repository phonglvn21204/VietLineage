package com.company.project.module.user.controller;

import com.company.project.module.user.service.UserActivityService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class UserActivityController {
    private final UserActivityService service;
    @PostMapping("/api/v1/users/me/activity")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void record() { service.record(); }
}
