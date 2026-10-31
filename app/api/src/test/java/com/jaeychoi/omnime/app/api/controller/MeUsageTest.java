package com.jaeychoi.omnime.app.api.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import com.jaeychoi.omnime.domain.integration.IntegrationFixture;
import com.jaeychoi.omnime.domain.integration.authorization.IntegrationQuota;
import com.jaeychoi.omnime.domain.integration.room.IntegrationRoomQuota;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationQuota;
import com.jaeychoi.omnime.domain.schedule.shift.ShiftBatchLimit;
import com.jaeychoi.omnime.support.common.QuotaPeriod;

/**
 * 사용량 응답의 모양. 앱이 이 본문 하나로 사용량 화면을 그리므로 필드 이름과 자리가 계약이다. 새 상한은
 * 기존 필드를 건드리지 않고 옆에 붙는다 — 이미 나가 있는 앱이 같은 본문을 읽는다.
 */
class MeUsageTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final Instant NOW = Instant.parse("2026-09-18T00:00:00Z");
    private static final Instant RESETS_AT = Instant.parse("2026-10-01T00:00:00Z");

    private final MockMvc mockMvc = MockMvcBuilders.standaloneSetup(new MeController(
                    // 사용량만 부른다. 프로필·닉네임·시간대·탈퇴는 이 계약과 관계가 없다.
                    null,
                    null,
                    null,
                    null,
                    new InterpretationQuota(
                            new InMemoryInterpretationJobs(),
                            userId -> new QuotaPeriod(Instant.parse("2026-09-01T00:00:00Z"), RESETS_AT),
                            30),
                    new IntegrationQuota(new IntegrationFixture.InMemoryConnections(), 1),
                    new IntegrationRoomQuota(3),
                    null,
                    null,
                    null,
                    null,
                    TestGuards.allowing(),
                    null,
                    new ShiftBatchLimit(62)))
            .setCustomArgumentResolvers(new FixedAccessToken(USER_ID, NOW))
            .setControllerAdvice(new ApiExceptionHandler())
            .build();

    /** 방 수 상한은 연동마다 따로 세므로 사용자 단위의 {@code used}가 없다. 상한만 실린다. */
    @Test
    void carriesTheRoomLimitPerIntegrationNextToTheExistingLimits() throws Exception {
        mockMvc.perform(get("/v1/me/usage"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.integrationRooms.limit").value(3))
                .andExpect(jsonPath("$.integrationRooms.used").doesNotExist())
                .andExpect(jsonPath("$.integrations.used").value(0))
                .andExpect(jsonPath("$.integrations.limit").value(1))
                .andExpect(jsonPath("$.monthlyInterpretations.used").value(0))
                .andExpect(jsonPath("$.monthlyInterpretations.limit").value(30))
                .andExpect(jsonPath("$.monthlyInterpretations.resetsAt").exists());
    }
}
