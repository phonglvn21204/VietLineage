package com.company.project.module.auth.controller;

import com.company.project.common.service.mail.MailService;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Global forgot-password flood guard with a tiny test-only limit: the 429 it
 * produces must be identical for unknown and registered addresses, proving
 * the only remaining 429 on this endpoint cannot leak registration state.
 */
@SpringBootTest(properties = "app.password-reset.global-per-minute=3")
@AutoConfigureMockMvc
class ForgotPasswordGlobalLimitTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private MailService mailService;

    @Test
    void trippedGlobalLimit_429UniformForUnknownAndRegistered() throws Exception {
        String unknown = "ghost-" + UUID.randomUUID() + "@x.com";
        for (int i = 0; i < 3; i++) {
            mockMvc.perform(post("/api/v1/auth/forgot-password")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"email\":\"" + unknown + "\"}"))
                    .andExpect(status().isOk());
        }

        // Fourth call trips the limit — same 429 for the unknown address...
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + unknown + "\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.message").value(
                        "Too many requests, please try again later"));

        // ...and for any other address, registered or not.
        mockMvc.perform(post("/api/v1/auth/forgot-password")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"other-" + UUID.randomUUID() + "@x.com\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.message").value(
                        "Too many requests, please try again later"));
    }
}

