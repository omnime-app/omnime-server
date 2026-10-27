package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

/** 에이전트의 모델 설정은 제공자 기본값으로 떨어지지 않는다 — 빠지면 기동이나 그 호출이 실패한다(2026-10-28). */
class AiPropertiesTest {

    @Test
    void anAgentWithoutModelsOrOutputLimitDoesNotStart() {
        assertThatThrownBy(() -> properties(Map.of("guide", new AiProperties.Task(List.of(), 8000, null))))
                .hasMessageContaining("ai.agents.guide.models");
        assertThatThrownBy(() -> properties(Map.of("guide", new AiProperties.Task(List.of("m"), null, null))))
                .hasMessageContaining("ai.agents.guide.max-output-tokens");
    }

    @Test
    void anAgentThatWasNotConfiguredFailsInsteadOfFallingBack() {
        AiProperties properties = properties(Map.of("guide", new AiProperties.Task(List.of("m1", "m2"), 8000, "low")));

        assertThat(properties.modelsForAgent("guide")).containsExactly("m1", "m2");
        assertThat(properties.maxOutputTokensForAgent("guide")).isEqualTo(8000);
        assertThatThrownBy(() -> properties.modelsForAgent("team")).isInstanceOf(IllegalStateException.class);
    }

    private static AiProperties properties(Map<String, AiProperties.Task> agents) {
        return new AiProperties(null, null, null, null, agents, null);
    }
}
