package com.jaeychoi.omnime.app.api.e2e;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/** 바깥으로 나가는 모델만 대역으로 바꾼다. 도구·관문·참조 표·대화 표·제안 규칙은 운영과 같은 빈이다. */
@TestConfiguration
class AgentE2EConfig {

    @Bean
    @Primary
    ReplayingAgentModel replayingAgentModel() {
        return new ReplayingAgentModel();
    }
}
