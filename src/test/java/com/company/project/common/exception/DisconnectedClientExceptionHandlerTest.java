package com.company.project.common.exception;

import java.io.IOException;
import org.apache.catalina.connector.ClientAbortException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.http.MediaType.APPLICATION_JSON;

class DisconnectedClientExceptionHandlerTest {
    private MockMvc mvc;

    @BeforeEach
    void setup() {
        mvc = MockMvcBuilders.standaloneSetup(new ConnectionController())
                .setControllerAdvice(new GlobalExceptionHandler(), new DisconnectedClientExceptionHandler())
                .build();
    }

    @Test
    void failedResponseDoesNotAttemptToSendErrorJson() throws Exception {
        var result = mvc.perform(get("/flush-failed")).andExpect(content().string("")).andReturn();
        assertThat(result.getResolvedException()).isInstanceOf(AsyncRequestNotUsableException.class);
        assertThat(result.getResponse().getContentType()).isNull();
    }

    @Test
    void tomcatClientAbortDoesNotAttemptToSendErrorJson() throws Exception {
        var result = mvc.perform(get("/client-aborted")).andExpect(content().string("")).andReturn();
        assertThat(result.getResolvedException()).isInstanceOf(ClientAbortException.class);
    }

    @Test
    void otherIoFailureRemainsAnError() throws Exception {
        mvc.perform(get("/io-failed").accept(APPLICATION_JSON))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Internal server error"));
    }

    @RestController
    static class ConnectionController {
        @GetMapping("/flush-failed")
        String flushFailed() throws AsyncRequestNotUsableException {
            throw new AsyncRequestNotUsableException("ServletOutputStream failed to flush", new IOException("aborted"));
        }

        @GetMapping("/client-aborted")
        String clientAborted() throws ClientAbortException {
            throw new ClientAbortException("aborted");
        }

        @GetMapping("/io-failed")
        String ioFailed() throws IOException {
            throw new IOException("upstream connection failed");
        }
    }
}
