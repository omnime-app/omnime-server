package com.jaeychoi.omnime.domain.roster.manage;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.RosterHolidays;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellCandidates;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheck;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;

import lombok.RequiredArgsConstructor;

/** 근무표의 다듬기 경고·칸 후보·사전 점검. 큐를 타지 않는다 — 코드 산수라 요청 안에서 답한다. */
@RequiredArgsConstructor
public class CheckRoster {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterHolidays holidays;

    public RosterCheck warnings(UUID userId, UUID rosterId) {
        return rules(userId, rosterId).check();
    }

    public CellCandidates candidates(UUID userId, UUID rosterId, LocalDate date, String shiftId, String positionId) {
        return rules(userId, rosterId).candidates(date, shiftId, positionId);
    }

    public RosterPrecheck precheck(UUID userId, UUID rosterId) {
        return rules(userId, rosterId).precheck();
    }

    /** 이미 읽은 근무표로 — 칸을 바꾼 뒤 같은 트랜잭션에서 다시 읽은 것을 검사할 때. */
    RosterCheck warningsOf(RosterSnapshot snapshot) {
        return rulesOf(snapshot).check();
    }

    private RosterRules rules(UUID userId, UUID rosterId) {
        gate.readable(userId, rosterId);
        return rulesOf(rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId)));
    }

    private RosterRules rulesOf(RosterSnapshot snapshot) {
        return new RosterRules(RosterSheet.of(
                snapshot,
                holidays.between(
                        snapshot.roster().startDate(), snapshot.roster().endDate())));
    }
}
