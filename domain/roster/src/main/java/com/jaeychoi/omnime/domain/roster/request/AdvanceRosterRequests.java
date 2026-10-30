package com.jaeychoi.omnime.domain.roster.request;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import com.jaeychoi.omnime.domain.roster.Rosters;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * 시간이 신청 받기를 움직이는 두 일(근무표 서버 설계 3절). 정기 작업({@code RosterRequestWorker})이 닫기 → 마감 하루 전 차례로 부른다 —
 * 마감이 이미 지난 근무표는 "내일 마감돼요"보다 먼저 닫힌다.
 *
 * <p>단계마다 해당하는 근무표를 {@code batchSize}개씩 id 차례로 끝까지 훑고, 줄마다 {@link RosterRequestWindow}가 따로 트랜잭션에서
 * 잠그고 다시 읽은 뒤 판단한다. 한 줄의 실패는 그 줄만 되돌리고 다음 줄로 간다 — 다음 회차가 다시 본다. 로그에는 근무표 id만 남긴다.
 */
@Slf4j
@RequiredArgsConstructor
public class AdvanceRosterRequests {

    private final Rosters rosters;
    private final RosterRequestWindow window;
    private final Clock clock;

    /** @return 닫은 근무표 수 */
    public int closeDue(int batchSize) {
        Instant now = clock.instant();
        return each(
                "close", batchSize, (after, limit) -> rosters.requestsClosingBy(now, after, limit), window::closeIfDue);
    }

    /** @return 마감 하루 전을 알린 근무표 수 */
    public int notifyDue(int batchSize) {
        Instant dueAt = clock.instant().plus(RosterRequestWindow.DUE_NOTICE);
        return each(
                "due", batchSize, (after, limit) -> rosters.requestsDueBy(dueAt, after, limit), window::notifyDueIfDue);
    }

    private static int each(String step, int batchSize, Page page, Predicate<UUID> work) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be positive");
        }
        int done = 0;
        UUID after = null;
        while (true) {
            List<UUID> found = page.of(after, batchSize);
            for (UUID rosterId : found) {
                try {
                    if (work.test(rosterId)) {
                        done++;
                    }
                } catch (RuntimeException failure) {
                    log.warn(
                            "roster requests {} failed: rosterId={} reason={}",
                            step,
                            rosterId,
                            failure.toString(),
                            failure);
                }
            }
            if (found.size() < batchSize) {
                return done;
            }
            after = found.getLast();
        }
    }

    @FunctionalInterface
    private interface Page {
        List<UUID> of(UUID after, int limit);
    }
}
