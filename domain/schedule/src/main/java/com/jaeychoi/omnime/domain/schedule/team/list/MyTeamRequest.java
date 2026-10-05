package com.jaeychoi.omnime.domain.schedule.team.list;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

/**
 * 내가 답할 것 하나 — 참여 요청이나 다시 묻기와 그 일정·모임.
 *
 * @param creatorName 일정 주인의 닉네임. 익명화된 사람이면 비어 있다
 * @param handedOver 만든 사람이 모임을 떠나 주인이 넘어갔다 — 그때 {@code creatorName}은 넘겨받은 관리자다
 */
public record MyTeamRequest(
        TeamScheduleRequest request,
        Schedule schedule,
        TeamCard team,
        TeamCategoryType categoryType,
        String creatorName,
        boolean handedOver) {}
