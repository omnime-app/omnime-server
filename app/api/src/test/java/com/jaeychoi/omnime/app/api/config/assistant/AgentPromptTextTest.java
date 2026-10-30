package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;

/** 에이전트 지시문은 바뀌는 값이 맨 끝 한 줄에만 있다 — 앞부분이 모든 요청에서 같아야 제공자의 접두어 캐시를 탄다. */
class AgentPromptTextTest {

    @ParameterizedTest
    @ValueSource(strings = {"agent-guide", "agent-schedule", "agent-team", "agent-roster", "agent-analyze"})
    void onlyTheLastLineChangesPerRequest(String key) {
        String monday =
                PromptCatalog.bundled().text(key, Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul"));
        String tuesday =
                PromptCatalog.bundled().text(key, Map.of("today", "2026-11-03 (Tue) 21:00", "zone", "Asia/Seoul"));

        String head = monday.substring(0, monday.strip().lastIndexOf('\n'));
        assertThat(tuesday).startsWith(head).doesNotContain("{");
        assertThat(monday.strip()).endsWith("Now: 2026-11-02 (Mon) 09:00 (Asia/Seoul)");
    }
}
