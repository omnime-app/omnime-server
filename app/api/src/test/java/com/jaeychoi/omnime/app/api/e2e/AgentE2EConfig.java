package com.jaeychoi.omnime.app.api.e2e;

import java.util.Map;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

/** 바깥으로 나가는 모델만 대역으로 바꾼다. 도구·관문·참조 표·대화 표·제안 규칙은 운영과 같은 빈이다. */
@TestConfiguration
class AgentE2EConfig {

    @Bean
    @Primary
    ReplayingAgentModel replayingAgentModel() {
        return new ReplayingAgentModel();
    }

    /**
     * 판정 모델(Jev)도 바깥이다. 언제나 확신이 낮다고 답해 앞문이 안내에게 넘긴다 — 시험의 대본이 안내부터 시작한다. 방 묶음의 "일정
     * 얘기인가"는 "ㅋㅋ"가 든 묶음만 아니라고 확신한다(잡담 거르기 시험).
     */
    @Bean
    @Primary
    DecisionGateway unsureDecisionGateway() {
        return request -> new Decision(
                Map.of(
                        "action", new Decision.Answer("NONE", 0.0, null),
                        "mixed", new Decision.Answer(null, 0, 0.0),
                        "relevant", new Decision.Answer(null, 0, request.state().contains("ㅋㅋ") ? 0.02 : 0.9)),
                "e2e-stub",
                AiUsage.unreported());
    }
}
