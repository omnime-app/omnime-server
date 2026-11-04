package com.jaeychoi.omnime.domain.roster.manage;

import java.time.LocalDate;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterHolidays;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.Rosters;
import com.jaeychoi.omnime.domain.roster.check.CellCandidates;
import com.jaeychoi.omnime.domain.roster.check.MemberTally;
import com.jaeychoi.omnime.domain.roster.check.RosterCheck;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheck;
import com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException;
import com.jaeychoi.omnime.domain.roster.check.RosterRules;
import com.jaeychoi.omnime.domain.roster.check.RosterSheet;
import com.jaeychoi.omnime.domain.roster.request.RosterRequests;
import com.jaeychoi.omnime.domain.roster.request.SubmittedRequests;

import lombok.RequiredArgsConstructor;

/**
 * 근무표의 다듬기 경고·칸 후보·사전 점검. 큐를 타지 않는다 — 코드 산수라 요청 안에서 답한다. 받아 둔 신청을 함께 본다 — "안 돼요"는
 * 반드시, 휴무 희망·원해요는 되도록이다({@link RosterRules}).
 */
@RequiredArgsConstructor
public class CheckRoster {

    private final Rosters rosters;
    private final RosterGate gate;
    private final RosterHolidays holidays;
    private final RosterRequests requests;

    public RosterCheck warnings(UUID userId, UUID rosterId) {
        return rules(userId, rosterId).check();
    }

    public CellCandidates candidates(UUID userId, UUID rosterId, LocalDate date, String shiftId, String positionId) {
        return rules(userId, rosterId).candidates(date, shiftId, positionId);
    }

    public RosterPrecheck precheck(UUID userId, UUID rosterId) {
        return rules(userId, rosterId).precheck();
    }

    /** 이미 읽은 근무표의 사전 점검 — 아직 저장하지 않은 근무표({@link CreateRoster#preview})도 된다. */
    public RosterPrecheck precheckOf(RosterSnapshot snapshot) {
        return rulesOf(snapshot).precheck();
    }

    /** 이미 읽은 근무표로 — 칸을 바꾼 뒤 같은 트랜잭션에서 다시 읽은 것을 검사할 때, 게시 전에 다시 셀 때. */
    public RosterCheck warningsOf(RosterSnapshot snapshot) {
        return rulesOf(snapshot).check();
    }

    /** 한 사람(근무 멤버 번호)의 합계(신청 반영 포함) — 이미 읽은 근무표로. 내 근무 요약은 게시된 revision을 준다. */
    public MemberTally tallyOf(RosterSnapshot snapshot, UUID memberId) {
        return rulesOf(snapshot).tallyOf(memberId);
    }

    /** 근무표에 들어온 신청 — 지금 근무할 멤버의 것만. 칠하기가 "안 돼요"를 막을 때 쓴다. */
    public SubmittedRequests requestsOf(RosterSnapshot snapshot) {
        SubmittedRequests all = requests.all(snapshot.roster().id());
        return SubmittedRequests.of(snapshot.members().stream()
                .filter(member -> !member.left())
                .flatMap(member -> all.of(member.memberId()).stream())
                .toList());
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
        return new RosterRules(sheetOf(snapshot));
    }

    /**
     * 규칙 검사가 보는 것 전부 — 공휴일, 근무표 경계, 지금 근무할 멤버의 신청. 풀이기도 같은 것으로 문제를 만든다(같은 조건이 두 곳에서 다르게
     * 읽히지 않게).
     */
    public RosterSheet sheetOf(RosterSnapshot snapshot) {
        Roster roster = snapshot.roster();
        LocalDate[] window = RosterSheet.neighbourWindow(roster.startDate(), roster.endDate());
        return RosterSheet.of(
                snapshot,
                holidays.between(roster.startDate(), roster.endDate()),
                rosters.neighbours(roster.teamId(), roster.id(), window[0], window[1])
                        .forMembers(snapshot.members()),
                requestsOf(snapshot));
    }
}
