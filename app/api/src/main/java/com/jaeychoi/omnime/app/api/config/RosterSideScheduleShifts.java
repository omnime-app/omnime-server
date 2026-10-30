package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.ScheduledShift;
import com.jaeychoi.omnime.domain.roster.rules.Position;
import com.jaeychoi.omnime.domain.schedule.team.ScheduleShifts;
import com.jaeychoi.omnime.domain.schedule.team.ShiftBadge;

import lombok.RequiredArgsConstructor;

/** 일정 쪽 창구 {@link ScheduleShifts}를 근무표 저장소로 채운다 — 일정 응답의 {@code team.shift}(D/E/N 약칭·근무 이름·포지션·색). */
@RequiredArgsConstructor
final class RosterSideScheduleShifts implements ScheduleShifts {

    private final Rosters rosters;

    @Override
    public Map<UUID, ShiftBadge> of(Collection<UUID> scheduleIds) {
        Map<UUID, ShiftBadge> badges = new HashMap<>();
        rosters.shiftsOfSchedules(scheduleIds).forEach((scheduleId, found) -> badges.put(scheduleId, badgeOf(found)));
        return badges;
    }

    private static ShiftBadge badgeOf(ScheduledShift found) {
        Position position = found.position();
        return new ShiftBadge(
                found.rosterId(),
                found.rosterTitle(),
                found.shift().code(),
                found.shift().name(),
                position == null ? null : position.name(),
                found.shift().color());
    }
}
