package com.jaeychoi.omnime.domain.schedule.team;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * 일정 쪽이 근무표에 묻는 창구 — 근무인 일정의 근무 표시. 일정 모듈은 근무표 모듈을 볼 수 없어 {@code app:api}가 근무표 저장소로 채운다.
 */
@FunctionalInterface
public interface ScheduleShifts {

    /** 근무를 모르는 조립과 시험. */
    ScheduleShifts NONE = (viewerId, scheduleIds) -> Map.of();

    /**
     * 일정마다 근무 표시. 근무가 아니거나 근무표가 없어졌으면 결과에 없다.
     *
     * @param viewerId 보는 사람 — 진행 중인 근무 바꾸기({@link ShiftBadge#swap})는 그 요청의 두 사람과 모임장에게만 싣는다
     */
    Map<UUID, ShiftBadge> of(UUID viewerId, Collection<UUID> scheduleIds);
}
