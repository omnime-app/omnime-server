package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;

import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

import lombok.extern.slf4j.Slf4j;

/**
 * 시간이 시간 투표를 움직이는 세 가지 일(설계 8절). 정기 작업({@code TeamTimePollWorker})이 마감 → 닫기 → 확정해 주세요 차례로 부른다
 * — 첫 후보가 이미 시작한 투표는 알리기 전에 닫힌다.
 *
 * <p>단계마다 해당하는 투표를 {@code batchSize}개씩 id 차례로 끝까지 훑고, 줄마다 {@link AdvanceTimePoll}이 따로 트랜잭션에서
 * 잠그고 다시 읽은 뒤 판단한다. 한 줄의 실패는 그 줄만 되돌리고 다음 줄로 간다 — 다음 회차가 다시 본다. 로그에는 투표 id만 남긴다(이름은
 * 사용자가 쓴 글이다).
 */
@Slf4j
public class AdvanceTimePolls {

    private final TimePolls polls;
    private final AdvanceTimePoll one;
    private final Clock clock;

    public AdvanceTimePolls(TimePolls polls, AdvanceTimePoll one, Clock clock) {
        this.polls = polls;
        this.one = one;
        this.clock = clock;
    }

    /** @return 마감한 투표 수 */
    public int closeDue(int batchSize) {
        Instant now = clock.instant();
        return each("close", batchSize, (after, limit) -> polls.deadlinePassed(now, after, limit), one::closeIfDue);
    }

    /** @return 닫은 투표 수 */
    public int expireDue(int batchSize) {
        Instant now = clock.instant();
        return each("expire", batchSize, (after, limit) -> polls.firstStartPassed(now, after, limit), one::expireIfDue);
    }

    /** @return "확정해 주세요"를 알린 투표 수 */
    public int nudgeDue(int batchSize) {
        Instant before = clock.instant().minus(AdvanceTimePoll.NUDGE_INTERVAL);
        return each("nudge", batchSize, (after, limit) -> polls.nudgeDue(before, after, limit), one::nudgeIfDue);
    }

    private static int each(String step, int batchSize, Page page, Predicate<UUID> work) {
        if (batchSize < 1) {
            throw new IllegalArgumentException("batchSize must be positive");
        }
        int done = 0;
        UUID after = null;
        while (true) {
            List<UUID> found = page.of(after, batchSize);
            for (UUID pollId : found) {
                try {
                    if (work.test(pollId)) {
                        done++;
                    }
                } catch (RuntimeException failure) {
                    log.warn("time poll {} failed: pollId={} reason={}", step, pollId, failure.toString(), failure);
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
