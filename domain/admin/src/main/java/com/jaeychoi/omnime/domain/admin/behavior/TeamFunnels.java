package com.jaeychoi.omnime.domain.admin.behavior;

import java.util.List;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/**
 * 분석 › 모임(2026-10-08 모임 CTA 기획 5절) — 묻는 것 넷의 답. 마지막 단계에 서버 표에서 센 것이 붙은 퍼널은 그 단계 이름에
 * {@code server_} 접두사가 있다(앱 이벤트가 아니라 모임 표가 진실이다).
 *
 * @param create 만들기 — 함께 탭 열람(tab_viewed tab=together) → team_create_started → team_created → team_invite_shared →
 *     server_first_member_joined(기간 안에 만든 모임에 기간 안에 멤버가 처음 들어온 모임장 수). 앞 넷은 앞 단계를 모두 거친 사람만 센다
 * @param join 참여 — team_invite_resolved(result=ok) → team_join_tapped → team_joined 또는 team_join_requested →
 *     server_approved(기간 안에 가입 신청이 받아들여진 사람 수)
 * @param inviteResults 초대를 연 결과(team_invite_resolved의 result별 — ok·expired·invalid·full·limit·denied)
 * @param schedulesCreated 모임 일정을 만든 사람·횟수(team_schedule_created)
 * @param scheduleResponses 모임 일정 응답 종류(team_schedule_responded의 action별)
 * @param timePolls 일정 조율 — time_poll_created → time_poll_answered → time_poll_decided. 단계마다 따로 센다(만드는 사람과 답하는
 *     사람이 다르다)
 * @param timePollManaged 만든 사람의 관리 손짓(time_poll_managed의 action별)
 */
public record TeamFunnels(
        MetricWindow window,
        EventFilter filter,
        List<FunnelStep> create,
        List<FunnelStep> join,
        List<FunnelValueCount> inviteResults,
        FunnelStep schedulesCreated,
        List<FunnelValueCount> scheduleResponses,
        List<FunnelStep> timePolls,
        List<FunnelValueCount> timePollManaged) {}
