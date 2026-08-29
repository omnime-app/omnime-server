package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

/**
 * 점검 모드가 켜져 있을 때의 계약. 컨텍스트는 Postgres/Redis에 붙지 않은 채로 뜨므로, 필터가 새서
 * 요청이 컨트롤러까지 갔다면 저장소 접근에서 500이 나 테스트가 깨진다 — "점검 중에는 저장소를
 * 건드리지 않는다"가 이렇게 증명된다.
 */
@SpringBootTest(
        properties = {
            "maintenance.enabled=true",
            "maintenance.message=서버 점검 중입니다. 03시에 다시 열립니다.",
            "maintenance.retry-after=15m"
        })
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MaintenanceModeTest {

    @Autowired
    private MockMvc mockMvc;

    /** 인증이 필요한 엔드포인트. 토큰이 없어도 401이 아니라 503이어야 한다 — 필터가 인증보다 앞선다. */
    @Test
    void anAuthenticatedEndpointAnswersWithAMaintenanceErrorResponse() throws Exception {
        mockMvc.perform(get("/v1/schedules"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.error").value("Service Unavailable"))
                .andExpect(jsonPath("$.timestamp").exists())
                .andExpect(jsonPath("$.message").value("서버 점검 중입니다. 03시에 다시 열립니다."));
    }

    /** 로그인은 인증 없이 열려 있는 경로다. 점검 중에는 여기도 막혀야 앱이 빈 화면 대신 안내를 띄운다. */
    @Test
    void anUnauthenticatedEndpointAnswersWithAMaintenanceErrorResponse() throws Exception {
        mockMvc.perform(post("/v1/auth/sign-in")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(header().string("Retry-After", "900"))
                .andExpect(jsonPath("$.status").value(503));
    }

    /** 평소라면 404가 나올 경로도 점검 중에는 503이다. 라우팅에 닿기 전에 끊기 때문이다. */
    @Test
    void anUnmappedApiPathAnswersWithAMaintenanceErrorResponse() throws Exception {
        mockMvc.perform(get("/v1/auth/does-not-exist"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }

    /** 점검 중에 모니터링까지 어두워지면 서버가 살아 있는지조차 알 수 없다. */
    @Test
    void actuatorHealthStaysReachable() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    /** 코드에서 생성되는 정적 스펙이라 저장소를 건드리지 않는다. 닫으려면 springdoc 설정이 따로 있다. */
    @Test
    void theOpenApiDocumentStaysReachable() throws Exception {
        mockMvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }
}
