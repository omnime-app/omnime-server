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
    @ValueSource(strings = {"agent-guide", "agent-schedule", "agent-team", "agent-messenger"})
    void onlyTheLastLineChangesPerRequest(String key) {
        String monday =
                PromptCatalog.bundled().text(key, Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul"));
        String tuesday =
                PromptCatalog.bundled().text(key, Map.of("today", "2026-11-03 (Tue) 21:00", "zone", "Asia/Seoul"));

        String head = monday.substring(0, monday.strip().lastIndexOf('\n'));
        assertThat(tuesday).startsWith(head).doesNotContain("{");
        assertThat(monday.strip()).endsWith("Now: 2026-11-02 (Mon) 09:00 (Asia/Seoul)");
    }

    /** 실측 10-31의 고침이 남은 지시문에 그대로 있다 — 모임 에이전트는 흐릿한 조율 답도 카드로 낸다. */
    @Test
    void theBenchFixesStayInTheTeamPrompt() {
        Map<String, String> now = Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul");
        assertThat(PromptCatalog.bundled().text("agent-team", now))
                .contains("Still call propose_poll_answer with your best reading instead of asking first");
    }

    /** 개인 근무는 일정 에이전트의 일이다(2026-11-06, 근무 에이전트에서 옮김) — 분은 서버가 센다. 앞문·안내도 일정으로 보낸다. */
    @Test
    void personalShiftsAreInTheSchedulePrompt() {
        Map<String, String> now = Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul");
        assertThat(PromptCatalog.bundled().text("agent-schedule", now))
                .contains(
                        "-> list_shift_types, then propose_shifts once with every working day",
                        "\"근무 끝\", \"퇴근\", \"이제 끝났다\" pass no length and no ended_at",
                        "Never work out the minutes yourself",
                        "-> get_shift_totals with period");
        assertThat(PromptCatalog.bundled().text("agent-guide", now))
                .contains("overtime such as \"2시간 연장했어\", \"근무 끝\", \"퇴근\", and shift hour totals) go to ask_schedule");
        assertThat(PromptCatalog.bundled().text("agent-route"))
                .contains("(putting them in, moving or deleting them, overtime, 연장, 퇴근, hour totals) are SHIFT");
    }

    /** Omni 밖 일의 한 줄은 앞문과 같은 문장이다 — 확신이 낮아 안내·일정·모임 에이전트가 받아도 같은 말을 한다(문구는 사용자 확정). */
    @Test
    void theOutsideLinesAreTheSameAsTheFrontDoors() {
        Map<String, String> now = Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul");
        String guide = PromptCatalog.bundled().text("agent-guide", now);
        String schedule = PromptCatalog.bundled().text("agent-schedule", now);
        for (OutsideOmni outside : OutsideOmni.values()) {
            assertThat(guide).as("guide " + outside).contains(outside.line());
            assertThat(schedule).as("schedule " + outside).contains(outside.line());
        }
        assertThat(PromptCatalog.bundled().text("agent-team", now))
                .contains(OutsideOmni.GROUP_ADMIN.line(), OutsideOmni.ROSTER.line());
    }

    /** 지운 도구·에이전트를 부르는 글이 남지 않았다(2026-11-06). */
    @Test
    void noPromptNamesARemovedTool() {
        Map<String, String> now = Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul");
        for (String key : java.util.List.of("agent-guide", "agent-schedule", "agent-team", "agent-messenger")) {
            assertThat(PromptCatalog.bundled().text(key, now))
                    .as(key)
                    .doesNotContain(
                            "ask_roster",
                            "has_active_roster",
                            "list_memos",
                            "write_memo",
                            "edit_memo",
                            "propose_memo",
                            "list_sharing",
                            "propose_share",
                            "propose_leave_schedule",
                            "get_settings",
                            "propose_settings",
                            "propose_create_team",
                            "propose_edit_team",
                            "propose_delete_team",
                            "propose_restore_team",
                            "propose_leave_team",
                            "propose_remove_member",
                            "propose_transfer_owner",
                            "propose_team_invite",
                            "propose_join_decision",
                            "list_join_requests",
                            "propose_roster",
                            "roster_session");
        }
    }

    /** 사진과 함께 온 말이 사진에 없는 날·시각을 채우고, 다르면 말이 이긴다(2026-11-06). */
    @Test
    void wordsWithPhotosFillInOrWin() {
        Map<String, String> now = Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul");
        for (String key : java.util.List.of("agent-guide", "agent-schedule", "agent-team")) {
            assertThat(PromptCatalog.bundled().text(key, now))
                    .as(key)
                    .contains("하루 밀려서 21일로 바뀌었대", "이 중에 토요일 것만", "never ask for a day the words already gave");
        }
    }

    /** 때 없는 일은 언제 할지 묻고 날을 말하면 일정으로 만든다(2026-11-06 결정 Q2 — 메모 카드를 갈음했다). */
    @Test
    void workWithNoTimeAsksWhen() {
        Map<String, String> now = Map.of("today", "2026-11-02 (Mon) 09:00", "zone", "Asia/Seoul");
        assertThat(PromptCatalog.bundled().text("agent-schedule", now))
                .contains(
                        "(\"세탁소 맡기기\", \"원단 구매\"): propose nothing and ask when to do it",
                        "propose_creates it on that day");
    }
}
