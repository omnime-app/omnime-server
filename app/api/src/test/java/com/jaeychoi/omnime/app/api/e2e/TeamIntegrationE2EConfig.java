package com.jaeychoi.omnime.app.api.e2e;

import java.util.Map;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiTask;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;
import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;

/**
 * 바깥으로 나가는 이음매만 대역으로 바꾼다 — 푸시 발송, 제공자 OAuth, 그리고 AI. 연동 → 선별 저장 → 해석 잡 → 모임 제안 → 처리의
 * 나머지는 전부 운영과 같은 빈이다. AI는 가르기에 "추가" 조각 하나, 추가 읽기에 새 일정 하나(확신 0.95)를 답한다. 에이전트 길(메신저
 * 묶음·AI 대화의 글)은 같은 일을 에이전트 모양으로 하는 대역({@link CannedAgentModel})이, 판정 모델(Jev)은 "모르겠다"고 답하는 대역이 맡는다 —
 * 앞문은 안내에게 넘기고, 방 묶음은 잡담이라 확신하지 않아 에이전트로 간다.
 */
@TestConfiguration
class TeamIntegrationE2EConfig {

    /** 추가 읽기(CREATE)의 답 모양 — 일정 한 건. */
    static final String CANNED_RESPONSE =
            """
            {"items":[{"title":"프로젝트 회의","startAt":"2026-11-12T15:00:00+09:00",
                       "endAt":"2026-11-12T16:00:00+09:00","allDay":false,"kind":"PLAIN","confidence":0.95}],
             "truncated":false}
            """;

    static final String ROUTED = "{\"pieces\":[{\"job\":\"CREATE\",\"text\":\"회의\",\"messages\":[]}]}";

    @Bean
    @Primary
    RecordingPushGateway recordingPushGateway(DeviceTokenRepository deviceTokens) {
        return new RecordingPushGateway(deviceTokens);
    }

    @Bean
    @Primary
    RecordingOAuthGateway recordingOAuthGateway() {
        return new RecordingOAuthGateway();
    }

    @Bean
    @Primary
    AiGateway cannedAiGateway() {
        // 가르기(ROUTE)는 조각 하나를 "추가"로 돌려주고, 나머지(추가 읽기)는 새 일정 하나를 답한다.
        return request -> new AiResponse(request.task() == AiTask.ROUTE ? ROUTED : CANNED_RESPONSE, "e2e-stub");
    }

    @Bean
    @Primary
    AgentModel cannedAgentModel() {
        return new CannedAgentModel();
    }

    @Bean
    @Primary
    DecisionGateway unsureDecisionGateway() {
        return request -> new Decision(
                Map.of(
                        "action", new Decision.Answer("NONE", 0.0, null),
                        "mixed", new Decision.Answer(null, 0, 0.0),
                        "relevant", new Decision.Answer(null, 0, 0.5)),
                "e2e-stub",
                AiUsage.unreported());
    }
}
