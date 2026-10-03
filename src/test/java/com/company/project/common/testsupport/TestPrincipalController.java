package com.company.project.common.testsupport;

import java.util.Map;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Test-only endpoint (src/test, never packaged) exposing the current
 * security principal so integration tests can assert the filter output.
 */
@RestController
@RequestMapping("/api/test")
public class TestPrincipalController {

    @GetMapping("/principal")
    public Map<String, Object> principal(Authentication authentication) {
        return Map.of(
                "userId", authentication.getPrincipal(),
                "authenticated", authentication.isAuthenticated());
    }
}

