package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 일정 에이전트의 도구 목록(2026-10-31 역할 점검). 도구 하나하나가 모델을 부를 때마다 맨 앞에 붙는 글이라, 지시문에 쓰는 법이 없는 도구는 무게만
 * 더한다. 목록을 그대로 적어 두어 도구를 더하거나 빼면 이 시험이 먼저 깨진다 — 고칠 때는 일정 지시문에 그 도구 쓰는 법이 있는지부터 본다.
 */
class ScheduleAgentToolsTest {

    /** 모임 일정 조율·모임 일정 목록·참여 답·사용량·보관함 읽기. 그 말은 앞문이 모임·안내로 보낸다. */
    private static final List<String> TEAM_AND_GUIDE_READS = List.of(
            "list_time_polls",
            "get_time_poll",
            "list_team_schedules",
            "get_team_responses",
            "get_usage",
            "list_held_requests");

    @Test
    void theScheduleAgentHoldsOnlyItsOwnTools() {
        assertThat(AssistantAgents.SCHEDULE.toolNames())
                .containsExactlyInAnyOrder(
                        "list_schedules",
                        "search_schedules",
                        "list_deleted_schedules",
                        "get_schedule",
                        "find_free_time",
                        "list_holidays",
                        "view_photos",
                        "propose_creates",
                        "propose_update",
                        "propose_cancel",
                        "propose_steps",
                        "propose_revision",
                        "dismiss_card",
                        "propose_course",
                        "propose_complete",
                        "propose_restore",
                        "get_edit_history",
                        "list_shift_types",
                        "get_shift_totals",
                        "propose_shifts",
                        "propose_shift_types",
                        "propose_shift_overtime");
    }

    /**
     * 새 일정은 하나든 여럿이든 {@code propose_creates} 한 번이다(2026-10-31) — 하나짜리를 함께 두면 도구가 늘고 모델이 하나씩 부르는 길이 남는다.
     * 메신저 에이전트는 하나짜리를 그대로 쓴다.
     */
    @Test
    void theScheduleAgentMakesNewSchedulesOnlyThroughTheBatchTool() {
        assertThat(AssistantAgents.SCHEDULE.allows("propose_creates")).isTrue();
        assertThat(AssistantAgents.SCHEDULE.allows("propose_create")).isFalse();
        assertThat(AssistantAgents.MESSENGER.allows("propose_create")).isTrue();
        assertThat(AssistantAgents.MESSENGER.allows("propose_creates")).isFalse();
    }

    /** Omni는 일정 일만 한다(2026-11-06) — 메모장·공유·나가기·앱 설정·모임 관리·근무표 도구는 어느 에이전트에도 없다. */
    @Test
    void noAgentHoldsTheToolsOfWorkOutsideOmni() {
        List<String> removed = List.of(
                "list_memos",
                "write_memo",
                "edit_memo",
                "propose_memo",
                "propose_memo_done",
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
                "ask_roster",
                "list_rosters",
                "propose_roster_cells",
                "roster_session_set",
                "suggest_steps");
        for (var agent : List.of(
                AssistantAgents.GUIDE,
                AssistantAgents.GUIDE_READ_ONLY,
                AssistantAgents.SCHEDULE,
                AssistantAgents.TEAM,
                AssistantAgents.MESSENGER)) {
            assertThat(agent.toolNames()).as(agent.key()).doesNotContainAnyElementsOf(removed);
        }
        assertThat(AssistantAgents.TEAM.allows("propose_invite_answer"))
                .as("모임 일정 초대 답하기는 남는다(Q1)")
                .isTrue();
    }

    @Test
    void groupAndUsageReadsLiveWithTheGroupAgentAndTheGuideNotTheScheduleAgent() {
        for (String tool : TEAM_AND_GUIDE_READS) {
            assertThat(AssistantAgents.SCHEDULE.allows(tool)).as(tool).isFalse();
            assertThat(AssistantAgents.GUIDE.allows(tool)).as(tool).isTrue();
        }
        assertThat(TEAM_AND_GUIDE_READS.subList(0, 4)).allMatch(AssistantAgents.TEAM::allows);
        assertThat(AssistantAgents.GUIDE_READ_ONLY.toolNames()).contains("get_usage", "list_held_requests");
    }

    /** 모임 일정을 바꾸거나 지울 대상은 일정 에이전트가 날짜·낱말로 찾는다 — 모임 일정 목록 없이도 고칠 수 있다. */
    @Test
    void theScheduleAgentStillFindsGroupSchedulesToChangeByDateOrWords() {
        assertThat(AssistantAgents.SCHEDULE.toolNames())
                .contains("list_schedules", "search_schedules", "propose_update", "propose_cancel");
    }

    /**
     * 카드 닫기는 도구 하나(2026-10-31 역할 점검 Q1) — 일정 제안 카드(p1)든 확인 카드(a1)든 {@code dismiss_card}다. 카드를 만드는 두 에이전트가 모두 든다.
     */
    @Test
    void closingAWaitingCardIsOneToolForEveryCardAgent() {
        for (var agent : List.of(AssistantAgents.SCHEDULE, AssistantAgents.TEAM)) {
            assertThat(agent.allows("dismiss_card")).as(agent.key()).isTrue();
            assertThat(agent.allows("dismiss_proposal")).as(agent.key()).isFalse();
        }
    }
}
