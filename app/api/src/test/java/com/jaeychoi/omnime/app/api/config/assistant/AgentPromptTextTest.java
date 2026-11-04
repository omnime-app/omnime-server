package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;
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

    /**
     * 실측 10-31의 고침이 글에 있다 — 안내는 끝의 근무 맥락 줄을 보고 맥락 없는 근무 말을 ask_roster로, 근무 에이전트는 기간 말을 period로·날 없는 칸
     * 바꾸기도 도구로·대신할 사람 찾기는 바로·call_next는 어느 결과에서나·근무 현황은 짧게. 맥락 줄의 머리는 서버가 붙이는 것과 같다.
     */
    @Test
    void theBenchFixesAreInTheGuideAndRosterPrompts() {
        Map<String, String> now = Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul");
        String guide = PromptCatalog.bundled().text("agent-guide", now);
        String roster = PromptCatalog.bundled().text("agent-roster", now);
        String line = new com.jaeychoi.omnime.app.api.config.assistant.roster.RosterTurnContext.Line(
                        true, false, 1, 0, 0, 0)
                .text();

        assertThat(line).startsWith("CONTEXT: has_active_roster=true");
        assertThat(guide).contains("\"CONTEXT: has_active_roster=true; …\"", "goes to ask_roster", "\"14일도 안 돼\"");
        assertThat(roster)
                .contains(
                        "go in period (THIS_WEEK, NEXT_WEEK",
                        "Call it even when the user did not say the day",
                        "call OPEN_CALL directly, no list first",
                        "A result with call_next: call that tool now",
                        "never read them all out",
                        "also pass replaces with that card's ref, only when the user corrects it",
                        "a day said only as a number (10일) goes as \"10\"",
                        "a named month goes in period too (11월 -> 2026-11)");
        assertThat(roster)
                .as("개인 근무는 근무 에이전트가 든다(2026-11-01) — 분은 서버가 센다")
                .contains(
                        "-> list_shift_types, then propose_shifts once with every working day",
                        "\"근무 끝\", \"퇴근\", \"이제 끝났다\" pass no length and no ended_at",
                        "Never work out the minutes yourself",
                        "-> get_shift_totals with period");
        assertThat(roster)
                .as("임시 멤버 넣기·회원으로 전환은 카드 도구 둘이다(임시 멤버 서버 3)")
                .contains(
                        "propose_roster_guest (",
                        "propose_roster_guest_conversion when one joined",
                        "they go in guests");
        assertThat(guide).contains("overtime such as \"2시간 연장했어\", \"근무 끝\", \"퇴근\"");
        assertThat(PromptCatalog.bundled().text("agent-route")).contains("연장, 퇴근) is ROSTER");
        assertThat(PromptCatalog.bundled().text("agent-team", now))
                .contains("Still call propose_poll_answer with your best reading instead of asking first");
    }
}
