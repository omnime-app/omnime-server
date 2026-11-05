package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Set;

import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentLimits;

/**
 * 운영의 에이전트들. 상한은 시작값이다 — 시험지로 정한다. 요청 하나의 최악 비용은 이 상한(반복 × (지시문 + 도구 정의 + 기억 +
 * 결과 상한))으로 정해진다.
 *
 * <p><b>Omni는 일정 만들기·바꾸기·지우기·관리만 한다</b>(2026-11-06 범위 줄이기). 모임 관리·근무표·일정 공유·메모장·앱 설정·AI 분석은 앱 화면의 일이고
 * Omni에는 그 도구가 없다 — 그런 말에는 앞문({@link JevTurnRouter})이나 안내가 정해 둔 한 줄로 그 화면을 알려 준다.
 *
 * <ul>
 *   <li>안내: 사람의 말을 받는다. 보기 질문은 직접 답하고, 바꾸는 일은 일정·모임 에이전트에게 맡긴다. 말로 답한다
 *   <li>일정: 맡은 일을 찾아보고 제안으로 만든다. 때가 없는 일은 언제 할지 묻는다. 안내에게 한 줄로 알린다. 개인 근무(근무 종류 보기·근무 넣기·
 *       근무 시간대 저장·연장 남기기·근무 합계)도 여기다(2026-11-06, 근무 에이전트에서 옮김) — "다음 주 월화 데이 근무 넣어 줘"는 일정을 넣는
 *       일이다. "치과 알림 꺼 줘"(일정 하나의 알림)는 일정 바꾸기({@code propose_update})다. 모임 일정 조율·모임 일정 목록·참여 답·사용량·보관함
 *       읽기는 두지 않는다(2026-10-31) — 지시문에 쓰는 법이 없고 그 말은 앞문이 모임·안내로 보낸다. 모임 일정을 바꾸거나 지울 대상은
 *       {@code list_schedules}·{@code search_schedules}가 보여 준다.
 *       새 일정은 하나든 여럿이든 {@code propose_creates} 한 번이다(2026-10-31) — 하나짜리({@code propose_create})를 함께 두지 않아 도구 수는
 *       그대로이고, 사진 한 장의 일정 열다섯이 도구 호출 한 번이다
 *       기다리는 카드 닫기는 일정 제안 카드(p1)든 확인 카드(a1)든 {@code dismiss_card} 하나다(2026-10-31) — 모임도 같은 도구다.
 *       일정 제안 카드를 닫는 것은 묶기 전처럼 일정·모임뿐이고, 그 가름은 도구 안 코드가 한다
 *   <li>모임: 모임 일정(만들기·바꾸기·지우기 — 바꾸기·지우기는 일정 에이전트와 같은 도구다)·모임 일정 초대 답·참여 신청, 일정 조율(열기·답·관리)을
 *       카드로 만든다. 남에게 닿는 일이라 언제나 사람이 누른다. 모임 자체의 관리(만들기·고치기·초대·가입 답·내보내기·지우기·나가기·모임장 넘기기)와
 *       근무표는 하지 않는다(2026-11-06)
 * </ul>
 */
public final class AssistantAgents {
    /**
     * 카드를 만드는 에이전트(일정·모임)의 상한. 도구를 부를 수 있는 모델 부르기는 다섯 번 그대로이고 도구 호출만 넉넉히 둔다 — 한 응답의 카드 상한(당시 5, 지금은 interpretation.max-events)과 날마다 하나씩
     * 살펴보기를 함께 하면 8번으로는 모자랐다(실측 10-31: "월화수목금토 조깅" 살펴보기 여섯에 카드 둘을 만들고 멈췄다). 도구 결과 하나는 그대로
     * 4000자이고, 상한에 닿으면 도구 없이 말로 답하는 부르기가 한 번 더 붙는다({@code AgentRunner}).
     */
    private static final AgentLimits CARD_AGENT_LIMITS = new AgentLimits(5, 6, 12, 4000);

    public static final AgentDefinition SCHEDULE = new AgentDefinition(
            "schedule",
            "agent-schedule",
            Set.of(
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
                    "propose_shift_overtime"),
            CARD_AGENT_LIMITS,
            true);

    public static final AgentDefinition TEAM = new AgentDefinition(
            "team",
            "agent-team",
            Set.of(
                    "list_teams",
                    "list_team_members",
                    "list_open_invites",
                    "list_schedules",
                    "search_schedules",
                    "find_free_time",
                    "list_holidays",
                    "view_photos",
                    "propose_team_event",
                    "propose_update",
                    "propose_cancel",
                    "propose_invite_answer",
                    "propose_time_poll",
                    "list_time_polls",
                    "get_time_poll",
                    "propose_poll_answer",
                    "propose_poll_action",
                    "list_team_schedules",
                    "get_team_responses",
                    "propose_team_apply",
                    "propose_application_decision",
                    "set_team_schedule_hidden",
                    "propose_revision",
                    "dismiss_card"),
            CARD_AGENT_LIMITS,
            true);

    /**
     * 메신저 묶음 — 사람이 없다. 남이 쓴 글이라 지시가 숨어 있을 수 있다: 말 답이 없고(버린다), 남에게 닿는 도구도, 모임·관리 도구도
     * 없다. 연동은 모두 모임에 붙어 있어(2026-10-05) 해석 길의 모임 연동처럼 새 일정만 그 모임의 제안으로 올린다 — 바꾸기·취소 도구가 없다
     * (연동한 사람의 개인 일정을 고치게 되어서). 할 수 있는 최대는 연동한 사람이 처리할 모임 제안을 만드는 것이다.
     */
    public static final AgentDefinition MESSENGER = new AgentDefinition(
            "messenger",
            "agent-messenger",
            Set.of("list_schedules", "list_holidays", "propose_create"),
            new AgentLimits(4, 4, 6, 4000),
            false);

    public static final AgentDefinition GUIDE = new AgentDefinition(
            "guide",
            "agent-guide",
            Set.of(
                    "list_schedules",
                    "show_schedules",
                    "search_schedules",
                    "get_schedule",
                    "find_free_time",
                    "list_holidays",
                    "view_photos",
                    "list_teams",
                    "list_team_members",
                    "list_open_invites",
                    "get_edit_history",
                    "get_usage",
                    "list_held_requests",
                    "list_time_polls",
                    "get_time_poll",
                    "list_team_schedules",
                    "get_team_responses",
                    "ask_schedule",
                    "ask_team"),
            new AgentLimits(6, 4, 10, 4000),
            true);

    /**
     * 앞문이 보기 질문으로 고른 턴의 안내 — 같은 지시문, 읽기 도구만. 맡기기·바꾸기 도구 정의가 빠져 보내는 글이 짧다. 만들거나
     * 바꾸라는 말이 섞였으면 앞문이 이리 보내지 않는다.
     */
    public static final AgentDefinition GUIDE_READ_ONLY = new AgentDefinition(
            "guide_read_only",
            "agent-guide",
            Set.of(
                    "list_schedules",
                    "show_schedules",
                    "search_schedules",
                    "get_schedule",
                    "find_free_time",
                    "list_holidays",
                    "view_photos",
                    "list_teams",
                    "list_team_members",
                    "list_open_invites",
                    "get_edit_history",
                    "get_usage",
                    "list_held_requests"),
            new AgentLimits(6, 4, 10, 4000),
            true);

    private AssistantAgents() {}
}
