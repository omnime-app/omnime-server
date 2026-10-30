package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.swap.RosterSwap.ClosedReason;

import lombok.RequiredArgsConstructor;

/**
 * 근무표 쪽 일이 열린 근무 바꾸기를 더는 맞지 않게 만들었다 — STALE로 닫는다(근무 바꾸기 서버 설계 3절). 근무표를 잠근 트랜잭션 안에서 부른다.
 *
 * <ul>
 *   <li>근무할 멤버가 근무표에서 빠졌거나 모임을 떠났다 — 그 사람이 걸린 요청.
 *   <li>근무표를 지웠다 — 그 근무표의 요청 전부.
 * </ul>
 *
 * 모임장이 게시본을 다시 게시해 걸린 칸이 바뀐 것은 여기서 닫지 않는다 — 다음 수락·승인이 칸을 견주어 닫는다.
 */
@RequiredArgsConstructor
public class CloseStaleRosterSwaps {

    private final RosterSwaps swaps;
    private final RosterSwapEvents events;

    /** @return 닫은 요청 수 */
    public int memberLeft(Roster roster, UUID userId, Instant now) {
        return close(
                roster,
                swaps.open(roster.id()).stream()
                        .filter(swap -> swap.involves(userId))
                        .toList(),
                ClosedReason.MEMBER_LEFT,
                now);
    }

    /** @return 닫은 요청 수 */
    public int rosterDeleted(Roster roster, Instant now) {
        return close(roster, swaps.open(roster.id()), ClosedReason.ROSTER_DELETED, now);
    }

    private int close(Roster roster, List<RosterSwap> open, ClosedReason reason, Instant now) {
        int closed = 0;
        for (RosterSwap swap : open) {
            RosterSwap stale = swap.closed(SwapStatus.STALE, reason, now);
            if (swaps.replace(stale, swap.status())) {
                events.closed(roster, stale, null);
                closed++;
            }
        }
        return closed;
    }
}
