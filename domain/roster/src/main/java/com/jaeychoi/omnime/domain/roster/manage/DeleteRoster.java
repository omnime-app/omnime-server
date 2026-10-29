package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;

import lombok.RequiredArgsConstructor;

/**
 * 근무표를 지운다(지움 표시). 게시된 근무표면 그 근무표가 만든 근무 일정도 모두 함께 지움 표시한다 — 멤버들 캘린더의 근무도 함께 사라진다
 * (화면 6절). 근무표와 일정은 한 트랜잭션이다.
 */
@RequiredArgsConstructor
public class DeleteRoster {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterCalendar calendar;
    private final Clock clock;

    public void delete(UUID userId, UUID rosterId) {
        gate.writable(userId, rosterId);
        rosters.locked(rosterId, locked -> {
                    if (locked.snapshot().roster().isPublished()) {
                        calendar.removeAll(rosterId, userId);
                    }
                    locked.softDelete(clock.instant());
                    return true;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
