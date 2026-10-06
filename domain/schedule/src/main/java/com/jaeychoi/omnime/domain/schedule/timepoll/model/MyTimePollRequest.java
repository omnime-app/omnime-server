package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import com.jaeychoi.omnime.domain.schedule.team.TeamCard;

/**
 * 내가 고를 시간 투표 하나 — 확인할 요청에 참여 요청과 함께 든다.
 *
 * @param creatorName 만든 사람의 닉네임. 익명화된 사람이면 비어 있다
 */
public record MyTimePollRequest(TimePoll poll, TeamCard team, String creatorName) {}
