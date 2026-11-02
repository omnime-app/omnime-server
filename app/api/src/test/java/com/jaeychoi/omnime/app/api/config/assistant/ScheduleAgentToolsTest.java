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
                        "list_memos",
                        "write_memo",
                        "propose_memo",
                        "propose_memo_done",
                        "list_sharing",
                        "propose_share",
                        "propose_course",
                        "propose_complete",
                        "propose_restore",
                        "propose_leave_schedule",
                        "edit_memo",
                        "get_edit_history",
                        "get_settings",
                        "propose_settings");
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

    /**
     * 내 일정 공유는 도구 하나(2026-10-31 역할 점검 Q2) — 묶기 전 넷이 돌아오면 모델이 고를 도구가 다시 는다. 공유받은 일정 나가기는 권한이 반대라 따로
     * 남는다.
     */
    @Test
    void sharingAPersonalScheduleIsOneToolAndLeavingStaysApart() {
        for (String old :
                List.of("propose_share_link", "propose_share_role", "propose_share_remove", "propose_share_stop")) {
            assertThat(AssistantAgents.SCHEDULE.allows(old)).as(old).isFalse();
        }
        assertThat(AssistantAgents.SCHEDULE.toolNames()).contains("propose_share", "propose_leave_schedule");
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
     * 카드 닫기는 도구 하나(2026-10-31 역할 점검 Q1) — 일정 제안 카드(p1)든 확인 카드(a1)든 {@code dismiss_card}다. 카드를 만드는 세 에이전트가 모두 든다.
     */
    @Test
    void closingAWaitingCardIsOneToolForEveryCardAgent() {
        for (var agent : List.of(AssistantAgents.SCHEDULE, AssistantAgents.TEAM, AssistantAgents.ROSTER)) {
            assertThat(agent.allows("dismiss_card")).as(agent.key()).isTrue();
            assertThat(agent.allows("dismiss_proposal")).as(agent.key()).isFalse();
        }
    }
}
