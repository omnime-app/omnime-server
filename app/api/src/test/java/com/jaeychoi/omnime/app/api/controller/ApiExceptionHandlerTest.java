package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.OffsetDateTime;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 바인딩·검증 실패는 핸들러가 없으면 Spring 기본 오류 본문으로 나간다. 클라이언트는
 * {@link ApiExceptionHandler.ErrorResponse} 하나만 디코딩하므로 그 형태를 고정한다.
 */
class ApiExceptionHandlerTest {

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new BindingProbeController())
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    @Test
    void aMissingRequiredQueryParameterIsAnErrorResponseWith400() throws Exception {
        mockMvc.perform(get("/probe/range").param("from", "2026-04-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.error").value("Bad Request"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.message").value("Missing required request parameter: to"));
    }

    @Test
    void aQueryParameterOfTheWrongTypeIsAnErrorResponseWith400() throws Exception {
        mockMvc.perform(get("/probe/range").param("from", "어제").param("to", "2026-05-01T00:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid request parameter: from"));
    }

    @Test
    void anInvalidRequestBodyIsAnErrorResponseWith400() throws Exception {
        mockMvc.perform(post("/probe").contentType(MediaType.APPLICATION_JSON).content("{\"title\":\" \"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Invalid request body: title"));
    }

    @Test
    void anUnparseableRequestBodyIsAnErrorResponseWith400() throws Exception {
        mockMvc.perform(post("/probe").contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Malformed request body"));
    }

    @RestController
    static class BindingProbeController {

        @GetMapping("/probe/range")
        String range(@RequestParam OffsetDateTime from, @RequestParam OffsetDateTime to) {
            return from + "/" + to;
        }

        @PostMapping("/probe")
        String create(@Valid @RequestBody ProbeRequest request) {
            return request.title();
        }
    }

    record ProbeRequest(@NotBlank String title) {}
}
