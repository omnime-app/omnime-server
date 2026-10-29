package com.jaeychoi.omnime.domain.roster.manage;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterMode;
import com.jaeychoi.omnime.domain.roster.RosterNotFoundException;
import com.jaeychoi.omnime.domain.roster.RosterStateException;
import com.jaeychoi.omnime.domain.roster.RosterStatus;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;

/**
 * 직접 배정 근무표의 "다음" — 만드는 중(DRAFT)에서 다듬기(EDITING)로. 이미 다듬기면 그대로 둔다(두 번 눌러도 같다). 사전 점검의
 * 부족은 막지 않는다 — 앱이 보여 주고 버튼을 끈다. 직접 배정은 부족해도 칸을 칠하며 경고로 볼 수 있어서다.
 */
@RequiredArgsConstructor
public class StartRosterEditing {

    private final Rosters rosters;
    private final RosterGate gate;
    private final Clock clock;

    /** @throws RosterStateException 신청 받기 근무표이거나(흐름이 아직 없다) 이미 지난 상태다 */
    public Roster start(UUID userId, UUID rosterId) {
        gate.writable(userId, rosterId);
        return rosters.locked(rosterId, locked -> {
                    Roster roster = locked.snapshot().roster();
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
                    Roster editing = roster.withStatus(RosterStatus.EDITING, clock.instant());
                    locked.updateStatus(RosterStatus.EDITING, editing.updatedAt());
                    return editing;
                })
                .orElseThrow(() -> new RosterNotFoundException(rosterId));
    }
}
