package com.jaeychoi.omnime.domain.schedule.team.list;

import java.util.Optional;

/**
 * 모임 하나의 일정 쪽 요약({@link GlanceMyTeamSchedules}).
 *
 * @param next 내 캘린더에서 이 모임의 다음 회차. 내다보는 기간 안에 없으면 비어 있다
 * @param pendingApplications 내가 주인인 이 모임 일정에 기다리는 참여 신청 수
 */
public record MyTeamGlance(Optional<NextTeamOccurrence> next, int pendingApplications) {}
