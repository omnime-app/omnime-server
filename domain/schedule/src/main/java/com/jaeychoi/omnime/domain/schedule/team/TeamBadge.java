package com.jaeychoi.omnime.domain.schedule.team;

import java.util.UUID;

/**
 * 일정 응답에 붙는 모임 표시 — 어느 모임(이름·색)이고 이 사람의 자리가 무엇이며 기다리는 다시 묻기가 있는지(설계 3절). 모임 일정이
 * 아니면 없다.
 *
 * @param name 모임 이름. 모임을 읽지 못했으면(그사이 완전 삭제) 비어 있다
 * @param color 모임 색 — 모임 일정의 색이다
 * @param categoryType 이 일정의 성격 — 모임 일정에는 개인 종류가 없어 앱은 이것으로 체크·D-day·코스를 그린다
 * @param pendingApplications 기다리는 참여 신청 수. 일정 주인의 상세에만 있다
 * @param handedOver 만든 사람이 모임을 떠나 주인이 넘어갔다 — 앱의 "만든 사람이 모임을 나가서 ‘…’ 님이 관리해요"
 * @param participantsCanEdit 참여자도 내용을 고칠 수 있나({@link ScheduleTeam#participantsCanEdit})
 * @param shift 근무표가 만든 근무면 그 근무 표시. 근무가 아니면 비어 있다
 */
public record TeamBadge(
        UUID teamId,
        String name,
        String color,
        MyPlace myPlace,
        Reconfirm reconfirm,
        TeamCategoryType categoryType,
        Integer pendingApplications,
        boolean handedOver,
        boolean participantsCanEdit,
        ShiftBadge shift) {}
