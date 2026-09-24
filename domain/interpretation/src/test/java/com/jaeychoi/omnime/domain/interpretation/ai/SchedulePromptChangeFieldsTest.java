package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;

/** 3단계(3b)에 더한 칸을 지시문이 묻는지, 그리고 변하는 값이 여전히 맨 뒤에 있는지. 실제 AI는 부르지 않는다. */
class SchedulePromptChangeFieldsTest {

    private static final Instant NOW = Instant.parse("2026-09-24T03:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    @Test
    void asksForTheNewFieldsAndKeepsTheNewNameApartFromTheQuery() {
        String prompt = new SchedulePrompt(NOW.atZone(SEOUL), 3, null).text();

        assertThat(prompt).contains("\"timeShiftMinutes\":int", "\"newTitle\":str", "\"category\":str");
        assertThat(prompt).contains("\"recent\":true", "\"occurrenceScope\":\"THIS|ALL\"");
        assertThat(prompt).contains("a NEW name the user wants goes in");
        assertThat(prompt).contains("changes.newTitle, never in query");
        assertThat(prompt)
                .contains("Never set it when a name or a date picks the event out - if query is set, recent is not.");
        // 이름 속의 반복 말("주간 회의")을 전부로 읽지 않게, "이번 주 ○○만"을 한 회차로 읽게(실측 2026-09-24).
        assertThat(prompt)
                .contains(
                        "A repeat word inside the event's name", "\"이번 주 회의만\"", "One occurrence is still scope ONE.");
        assertThat(SchedulePrompt.VERSION).isEqualTo("schedule-changes-2026-09-24");
    }

    /** 변하는 값(지금·날짜 표·날짜 든 예시·HINT)이 앞에 오면 접두어가 매번 달라져 프롬프트 캐싱을 못 탄다. */
    @Test
    void keepsEverythingThatChangesAfterTheFixedPart() {
        String monday = new SchedulePrompt(Instant.parse("2026-09-21T00:00:00Z").atZone(SEOUL), 3, null).text();
        String friday = new SchedulePrompt(Instant.parse("2026-09-25T09:30:00Z").atZone(SEOUL), 3, "내일이 아니라 모레").text();

        String fixed = monday.substring(0, monday.indexOf("Now: "));
        assertThat(friday).startsWith(fixed);
        assertThat(fixed).contains("\"그거 공부로 옮겨줘\"").doesNotContain("2026-");
    }
}
