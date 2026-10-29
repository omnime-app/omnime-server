package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/** 근무표를 지운다(지움 표시). 게시 전이라 멤버 캘린더에 닿는 것이 없다 — 게시된 근무표 지우기는 게시와 함께. */
@RequiredArgsConstructor
public class DeleteRoster {

    private final Rosters rosters;
    private final RosterGate gate;
    private final Clock clock;

    public void delete(UUID userId, UUID rosterId) {
        gate.writable(userId, rosterId);
        rosters.locked(rosterId, locked -> {
                    locked.softDelete(clock.instant());
                    return true;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
