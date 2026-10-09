package com.jaeychoi.omnime.domain.schedule.team.create;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;

/**
 * 모임 일정 만들기 입력. 일정 칸은 {@code POST /v1/schedules}와 같다 — 종류·색·외부 캘린더 짝은 받아도 버린다(모임 일정에는 개인
 * 종류가 없고 색은 모임 색이다).
 *
 * @param categoryType 성격. 반드시 있어야 한다
 * @param audience 누구에게. 비우면 멤버 모두. 기념일은 무엇을 보내도 멤버 모두다
 * @param targetUserIds 고른 멤버. {@link TeamAudience#SELECTED}일 때만 본다
 * @param applyOpen 신청 받기. 비우면 받는다. 멤버 모두에게 보낸 일정과 기념일은 늘 받는다
 * @param participantsCanEdit 참여자도 내용을 고칠 수 있나. 거짓이 기본이다 — 만든 사람만 고친다(2026-10-09 결정)
 */
public record NewTeamSchedule(
        NewSchedule schedule,
        TeamCategoryType categoryType,
        TeamAudience audience,
        List<UUID> targetUserIds,
        Boolean applyOpen,
        boolean participantsCanEdit) {

    public NewTeamSchedule {
        audience = audience == null ? TeamAudience.ALL : audience;
        targetUserIds = targetUserIds == null ? List.of() : List.copyOf(targetUserIds);
    }

    /** 참여자 편집을 따로 말하지 않은 입력 — 기본인 만든 사람만 고친다. */
    public NewTeamSchedule(
            NewSchedule schedule,
            TeamCategoryType categoryType,
            TeamAudience audience,
            List<UUID> targetUserIds,
            Boolean applyOpen) {
        this(schedule, categoryType, audience, targetUserIds, applyOpen, false);
    }
}
