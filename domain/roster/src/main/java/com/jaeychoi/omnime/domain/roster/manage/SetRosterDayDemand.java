package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.DayDemand;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/**
 * 특정 날 인원 — 그날만 근무 규칙과 다르게(0이면 그날 그 칸은 근무 없음). 그날 것을 통째로 바꾼다. 근무 규칙(틀)은 그대로다. 게시된 적이 있는
 * 근무표의 지난날(근무표 시간대의 오늘보다 앞선 날)은 바꾸지 않는다(409 {@code ROSTER_DAY_PASSED}).
 */
@RequiredArgsConstructor
public class SetRosterDayDemand {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterLimits limits;
    private final Clock clock;

    /** @param entries 그날의 칸들. 비면 그날은 근무 규칙 그대로 */
    public List<DayDemand> replace(UUID userId, UUID rosterId, LocalDate date, List<DayDemand> entries) {
        gate.writable(userId, rosterId);
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    Roster roster = EditRosterMembers.requireChangeable(
                            locked.snapshot().roster());
                    RosterInputs inputs = new RosterInputs(roster, limits);
                    inputs.requireInPeriod(date);
                    Instant now = clock.instant();
                    roster.requireNotPast(date, now);
                    if (entries.stream().anyMatch(entry -> !date.equals(entry.date()))) {
                        throw new InvalidRosterException(
                                Reason.DATE_OUTSIDE_PERIOD, "entries must be on the given date");
                    }
                    List<DayDemand> accepted = inputs.dayDemands(entries);
                    locked.replaceDayDemand(date, accepted, now);
                    return accepted;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
