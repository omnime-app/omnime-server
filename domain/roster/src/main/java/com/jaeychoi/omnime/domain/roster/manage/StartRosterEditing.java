package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterSnapshot;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/**
 * 직접 배정 근무표의 "다음" — 만드는 중(DRAFT)에서 다듬기(EDITING)로. 이미 다듬기면 그대로 둔다(두 번 눌러도 같다).
 *
 * <p><b>사전 점검에서 모자라면 막는다</b>(409 {@code ROSTER_PRECHECK_FAILED}, 2026-10-30 "서버는 클라를 믿지 않는다"). 앱이 버튼을 꺼
 * 두지만 서버가 같은 산수({@link CheckRoster#requirePrecheckPasses})로 다시 본다 — 잠근 근무표를 다시 읽은 값으로.
 */
@RequiredArgsConstructor
public class StartRosterEditing {

    private final Rosters rosters;
    private final RosterGate gate;
    private final CheckRoster check;
    private final Clock clock;

    /**
     * @throws RosterStateException 신청 받기 근무표이거나(신청 받기 시작을 지난다) 이미 지난 상태다
     * @throws com.jaeychoi.omnime.domain.roster.check.RosterPrecheckFailedException 사전 점검에서 모자람이 나왔다
     */
    public Roster start(UUID userId, UUID rosterId) {
        gate.writable(userId, rosterId);
        return rosters.locked(rosterId, locked -> {
                    gate.writable(userId, rosterId);
                    RosterSnapshot snapshot = locked.snapshot();
                    Roster roster = snapshot.roster();
                    if (roster.mode() == RosterMode.REQUESTS) {
                        throw new RosterStateException(
                                roster.id(), roster.status(), RosterStateException.Reason.REQUESTS_NOT_AVAILABLE);
                    }
                    if (roster.status() == RosterStatus.EDITING) {
                        return roster;
                    }
                    if (roster.status() != RosterStatus.DRAFT) {
                        throw new RosterStateException(
                                roster.id(), roster.status(), RosterStateException.Reason.NOT_CHANGEABLE);
                    }
                    check.requirePrecheckPasses(snapshot);
                    Roster editing = roster.withStatus(RosterStatus.EDITING, clock.instant());
                    locked.updateStatus(RosterStatus.EDITING, editing.updatedAt());
                    return editing;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
