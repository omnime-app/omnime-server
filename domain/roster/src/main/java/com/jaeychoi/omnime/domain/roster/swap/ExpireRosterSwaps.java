package com.jaeychoi.omnime.domain.roster.swap;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 마감 정기 작업(근무 바꾸기 서버 설계 6절) — 마감(걸린 칸 중 가장 이른 근무 시작 − 바꿀 수 있는 때)이 지난 열린 요청(PENDING_*)을 EXPIRED로 닫는다.
 * 대신할 사람 찾기는 물은 사람의 초대도 함께 닫힌다(요청이 닫히면 맡기·어려워요가 막힌다). 알림은 {@link RosterSwapEvents#closed}가 보낸다.
 *
 * <p><b>여러 번·여러 대가 돌아도 한 번이다.</b> 근무표마다 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고({@link Rosters#lockedIfFree}) 열린
 * 요청을 다시 읽어, 상태가 그대로일 때만 바꾼다({@link RosterSwaps#replace}의 조건부 쓰기). 남이 잡고 있으면 이번에는 거르고 다음 회차가
 * 본다. 한 번 EXPIRED가 되면 다시 나오지 않으므로 닫힘 알림도 한 번이다 — 알림 열쇠가 한 번 더 막는다. 재전송 큐는 없다.
 *
 * <p>수락·승인 때 마감이 지났으면 그 자리에서도 닫는다({@code AnswerRosterSwap}) — 이 작업은 아무도 누르지 않은 요청을 닫는다.
 *
 * <p><b>끝난 모임의 요청도 닫는다.</b> 끝난 모임에서는 아무도 답할 수 없어(410) 열린 요청은 영영 "기다리는 중"으로 남는다 — 마감이 지난 것을
 * 지난 것으로 적는 일은 새 약속을 만들지 않는다. 되살린 모임도 마감이 지난 요청을 열린 채로 돌려받지 않는다.
 */
@Slf4j
@RequiredArgsConstructor
public class ExpireRosterSwaps {

    private final Rosters rosters;
    private final RosterSwaps swaps;
    private final RosterSwapEvents events;
    private final Clock clock;

    /** @return 닫은 요청 수 */
    public int expireDue(int batchSize) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be positive");
        }
        Instant now = clock.instant();
        int done = 0;
        UUID after = null;
        while (true) {
            List<UUID> found = swaps.rostersWithExpiredSwaps(now, after, batchSize);
            for (UUID rosterId : found) {
                try {
                    done += expireIn(rosterId, now);
                } catch (RuntimeException failure) {
                    log.warn("roster swap expiry failed: rosterId={} reason={}", rosterId, failure.toString(), failure);
                }
            }
            if (found.size() < batchSize) {
                return done;
            }
            after = found.getLast();
        }
    }

    private int expireIn(UUID rosterId, Instant now) {
        return rosters.lockedIfFree(rosterId, locked -> {
                    Roster roster = locked.snapshot().roster();
                    int closed = 0;
                    for (RosterSwap swap : swaps.open(rosterId)) {
                        if (now.isBefore(swap.deadline())) {
                            continue;
                        }
                        RosterSwap expired = swap.closed(SwapStatus.EXPIRED, null, now);
                        if (swaps.replace(expired, swap.status())) {
                            events.closed(roster, expired, null);
                            closed++;
                        }
                    }
                    return closed;
                })
                .orElse(0);
    }
}
