package com.jaeychoi.omnime.app.api.config.assistant;

import java.util.Set;

import com.jaeychoi.omnime.domain.assistant.AgentDefinition;
import com.jaeychoi.omnime.domain.assistant.AgentLimits;

/**
 * 운영의 에이전트들. 상한은 시작값이다 — 시험지로 정한다. 요청 하나의 최악 비용은 이 상한(반복 × (지시문 + 도구 정의 + 기억 +
 * 결과 상한))으로 정해진다.
 *
 * <ul>
 *   <li>안내: 사람의 말을 받는다. 보기 질문은 직접 답하고, 바꾸는 일은 일정 에이전트에게 맡긴다. 근무 일은 근무 에이전트에게 맡긴다 — 안내에는
 *       근무 읽기 도구가 없다. 말로 답한다
 *   <li>일정: 맡은 일을 찾아보고 제안으로 만든다. 때가 없는 일은 메모로 묻는다. 내 일정의 공유는 카드로 만든다. 안내에게 한 줄로 알린다.
 *       설정 바꾸기 카드도 여기다(2026-10-29) — "알림 꺼 줘"가 일정 하나의 알림(propose_update)인지 앱 알림(propose_settings)인지
 *       두 도구를 함께 든 쪽이 가른다. 앞문은 설정 말을 곧바로 이리 보낸다. 모임 일정 조율·모임 일정 목록·참여 답·사용량·보관함 읽기는 두지 않는다
 *       (2026-10-31) — 지시문에 쓰는 법이 없고 그 말은 앞문이 모임·안내로 보낸다. 모임 일정을 바꾸거나 지울 대상은 {@code list_schedules}·
 *       {@code search_schedules}가 보여 준다.
 *       내 일정 공유(새 링크·자리·한 사람 빼기·멈추기)는 {@code propose_share} 하나다(2026-10-31) — 대상·권한·처리가 같아 넷을 묶었고 카드
 *       종류는 그대로다. 공유받은 일정 나가기({@code propose_leave_schedule})는 권한이 반대라 따로다.
 *       새 일정은 하나든 여럿이든 {@code propose_creates} 한 번이다(2026-10-31) — 하나짜리({@code propose_create})를 함께 두지 않아 도구 수는
 *       그대로이고, 사진 한 장의 일정 열다섯이 도구 호출 한 번이다
 *       기다리는 카드 닫기는 일정 제안 카드(p1)든 확인 카드(a1)든 {@code dismiss_card} 하나다(2026-10-31) — 모임·근무도 같은 도구다.
 *       일정 제안 카드를 닫는 것은 묶기 전처럼 일정·모임뿐이고, 그 가름은 도구 안 코드가 한다
 *   <li>모임: 모임 일정(만들기·바꾸기·지우기 — 바꾸기·지우기는 일정 에이전트와 같은 도구다)·참여 답·참여 신청, 일정 조율(열기·답·관리)과 모임 관리(만들기·고치기·초대·가입 답·내보내기·지우기·
 *       나가기·모임장 넘기기·되살리기)를 카드로 만든다. 남에게 닿거나
 *       되돌리기 어려운 일이라 언제나 사람이 누른다. 근무표 일은 하지 않는다(근무 에이전트)
 *   <li>근무(2026-10-30): 근무표·교대·근무 신청·근무 바꾸기, 개인 근무 넣기·연장·합계(2026-11-01). 보기는 바로, 내 신청 칠하기는 자동 모드·확신 높음이면 바로, 나머지는 늘 카드.
 *       모임장인지·지난날인지·마감인지·조건 위반인지는 도구 안 코드가 가른다. 맡은 일 밖(내 일정 만들기 등)은 하지 않고 말로 가른다 —
 *       다시 맡기지 못한다(내 일정·모임 멤버는 자기 읽기 도구로 본다)
 * </ul>
 */
public final class AssistantAgents {
    /**
     * 카드를 만드는 에이전트(일정·모임·근무)의 상한. 도구를 부를 수 있는 모델 부르기는 다섯 번 그대로이고 도구 호출만 넉넉히 둔다 — 한 응답의 카드 상한(당시 5, 지금은 interpretation.max-events)과 날마다 하나씩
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
                    "propose_settings"),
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
                    "list_join_requests",
                    "propose_team_event",
                    "propose_update",
                    "propose_cancel",
                    "propose_invite_answer",
                    "propose_time_poll",
                    "propose_create_team",
                    "propose_edit_team",
                    "propose_team_invite",
                    "propose_join_decision",
                    "propose_remove_member",
                    "propose_delete_team",
                    "list_time_polls",
                    "get_time_poll",
                    "propose_poll_answer",
                    "propose_poll_action",
                    "list_team_schedules",
                    "get_team_responses",
                    "propose_team_apply",
                    "propose_application_decision",
                    "set_team_schedule_hidden",
                    "propose_leave_team",
                    "propose_transfer_owner",
                    "propose_restore_team",
                    "propose_revision",
                    "dismiss_card"),
            CARD_AGENT_LIMITS,
            true);

    /**
     * 근무 에이전트(기획 2026-10-30) — 앞문이 근무 말을 곧바로 보내거나 안내가 {@code ask_roster}로 맡긴다. 읽기 도구는 근무표 아홉과 내
     * 일정·모임·공휴일 넷, 근무표 만들기 세션(7-2절) 셋(시작·채우기·되돌아가기), 카드 도구는 근무표 열과 세션 확인 카드 둘(근무 규칙·근무표),
     * 카드 닫기다. 세션은 서버가 들고 매 턴 지시문 끝에 붙는다.
     *
     * <p>개인 근무도 여기다(2026-10-31 정정, 개인 근무 서버 설계 8절) — 내 근무 종류·시간대 보기, 근무·연장 합계, 근무 넣기(근무 종류 하나에 카드
     * 한 장), 근무 시간대 저장(늘 카드), 연장 남기기(2026-11-01). 개인 근무를 보는 것은 {@code list_schedules}다(근무 시간대가 실린다).
     */
    public static final AgentDefinition ROSTER = new AgentDefinition(
            "roster",
            "agent-roster",
            Set.of(
                    "list_rosters",
                    "list_my_shifts",
                    "get_roster_day",
                    "get_roster_status",
                    "list_roster_candidates",
                    "get_roster_requests",
                    "list_my_roster_swaps",
                    "list_roster_swap_approvals",
                    "list_swap_candidates",
                    "list_schedules",
                    "list_teams",
                    "list_team_members",
                    "list_holidays",
                    "view_photos",
                    "propose_roster_request",
                    "propose_roster_cells",
                    "propose_roster_action",
                    "propose_roster_deadline",
                    "propose_roster_guest",
                    "propose_roster_guest_conversion",
                    "propose_roster_ask",
                    "propose_roster_swap_decision",
                    "propose_roster_swap",
                    "propose_roster_swap_answer",
                    "propose_roster_ask_answer",
                    "propose_roster_owner_alert",
                    "list_shift_types",
                    "get_shift_totals",
                    "propose_shifts",
                    "propose_shift_types",
                    "propose_shift_overtime",
                    "roster_session_start",
                    "roster_session_set",
                    "roster_session_back",
                    "roster_rule_confirm",
                    "roster_confirm",
                    "dismiss_card"),
            CARD_AGENT_LIMITS,
            true);

    /**
     * ✦ AI 분석 — 일정 하나와 그 메모를 읽고 제안한다. 분석 도구에는 대상 칸이 없다(이 요청의 일정으로 못 박힌다). 달력은 새 일정의 날을
     * 놓을 때 살펴볼 수 있다. 말 답은 대화의 분석 턴에 실린다.
     */
    public static final AgentDefinition ANALYZE = new AgentDefinition(
            "analyze",
            "agent-analyze",
            Set.of(
                    "list_schedules",
                    "find_free_time",
                    "list_holidays",
                    "suggest_steps",
                    "suggest_new",
                    "suggest_edit",
                    "suggest_course"),
            new AgentLimits(5, 4, 8, 4000),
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
                    "list_memos",
                    "get_edit_history",
                    "get_usage",
                    "list_held_requests",
                    "list_time_polls",
                    "get_time_poll",
                    "list_team_schedules",
                    "get_team_responses",
                    "get_settings",
                    "ask_schedule",
                    "ask_team",
                    "ask_roster"),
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
                    "list_memos",
                    "get_edit_history",
                    "get_usage",
                    "list_held_requests",
                    "get_settings"),
            new AgentLimits(6, 4, 10, 4000),
            true);

    private AssistantAgents() {}
}
