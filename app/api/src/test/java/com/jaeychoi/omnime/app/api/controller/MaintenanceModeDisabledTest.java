package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/** 기본값은 꺼짐이다. 필터가 있다는 이유만으로 평소 응답이 달라지면 안 된다. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MaintenanceModeDisabledTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void anAuthenticatedEndpointStillAnswersWith401WithoutAToken() throws Exception {
        mockMvc.perform(get("/v1/schedules"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().doesNotExist("Retry-After"));
    }

    @Test
    void anUnmappedApiPathStillAnswersWith404() throws Exception {
        mockMvc.perform(get("/v1/auth/does-not-exist")).andExpect(status().isNotFound());
    }

    @Test
    void actuatorHealthStillAnswersWith200() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }
}
