package com.jaeychoi.omnime.domain.roster.manage;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterHolidays;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellCandidates;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheck;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException;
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

    /** 이미 읽은 근무표로 — 칸을 바꾼 뒤 같은 트랜잭션에서 다시 읽은 것을 검사할 때, 게시 전에 다시 셀 때. */
    public RosterCheck warningsOf(RosterSnapshot snapshot) {
        return rulesOf(snapshot).check();
    }

    /**
     * 사전 점검이 다음 단계로 넘어가도 되는지 — 모자람이 하나라도 있으면 막는다. 다듬기 시작(직접 배정)이 부르고, 사전 점검에 기대는 다음
     * 상태 넘김(신청 받기 시작 등)도 이것을 부른다. 앱이 버튼을 꺼 두는 것과 상관없이 서버가 같은 산수로 다시 본다.
     *
     * @throws RosterPrecheckFailedException 모자람이 있다(409) — 점검 결과를 그대로 든다
     */
    public void requirePrecheckPasses(RosterSnapshot snapshot) {
        RosterPrecheck precheck = rulesOf(snapshot).precheck();
        if (precheck.shortage()) {
            throw new RosterPrecheckFailedException(snapshot.roster().id(), precheck);
        }
    }

    private RosterRules rules(UUID userId, UUID rosterId) {
        gate.readable(userId, rosterId);
        return rulesOf(rosters.snapshot(rosterId).orElseThrow(() -> new RosterNotFoundException(rosterId)));
    }

    /** 이번 근무표와 같은 모임의 게시된 다른 근무표(근무표 경계)로 — 경고·칸 후보·사전 점검이 모두 이것을 쓴다. */
    private RosterRules rulesOf(RosterSnapshot snapshot) {
        Roster roster = snapshot.roster();
        LocalDate[] window = RosterSheet.neighbourWindow(roster.startDate(), roster.endDate());
        return new RosterRules(RosterSheet.of(
                snapshot,
                holidays.between(roster.startDate(), roster.endDate()),
                rosters.neighbours(roster.teamId(), roster.id(), window[0], window[1])));
    }
}
