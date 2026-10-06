package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 정기 작업의 투표 한 줄(설계 8절) — 줄마다 따로 트랜잭션이다. 투표 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고({@link
 * TimePolls#lockIfFree}) 다시 읽은 값으로 판단한다. 남이 잡고 있거나 그사이 조건이 바뀌었으면 아무것도 하지 않는다. 고르는 일은
 * {@link AdvanceTimePolls}가 한다.
 *
 * <ul>
 *   <li><b>마감</b> — 모으는 중이고 마감 시각이 지났다 → CLOSED(DEADLINE). 만든 사람에게 "응답이 마감됐어요"
 *       ({@link TeamTimePollEvents#deadlinePassed}), 고르지 않은 사람에게 불참 처리({@link TeamTimePollEvents#missed}).
 *   <li><b>닫기</b> — 마감했고 정하지 않았는데 첫 후보가 시작했다 → EXPIRED. 만든 사람에게({@link TeamTimePollEvents#expired}).
 *   <li><b>확정해 주세요</b> — 마감했고 정하지 않았고 마지막 알림(없으면 마감한 때)에서 하루가 지났다 → 만든 사람에게 하루 한 번
 *       ({@link TeamTimePollEvents#nudged}). 첫 후보가 이미 시작했으면 알리지 않는다 — 닫기가 먼저다.
 * </ul>
 */
public class AdvanceTimePoll {

    /** "확정해 주세요" 알림 사이의 간격. */
    public static final Duration NUDGE_INTERVAL = Duration.ofHours(24);

    private final TimePolls polls;
    private final TeamTimePollEvents events;
    private final Clock clock;

    public AdvanceTimePoll(TimePolls polls, TeamTimePollEvents events, Clock clock) {
        this.polls = polls;
        this.events = events;
        this.clock = clock;
    }

    /** @return 마감했으면 참 */
    @Transactional
    public boolean closeIfDue(UUID pollId) {
        Instant now = clock.instant();
        TimePoll poll = polls.lockIfFree(pollId).orElse(null);
        if (poll == null || !poll.isOpen() || poll.deadlineAt().isAfter(now)) {
            return false;
        }
        List<UUID> missed = polls.membersOf(pollId).stream()
                .filter(TimePollMember::pending)
                .map(TimePollMember::userId)
                .toList();
        polls.close(pollId, TimePollCloseReason.DEADLINE, now);
        TimePoll closed = poll.closed(TimePollCloseReason.DEADLINE, now);
        events.deadlinePassed(closed);
        if (!missed.isEmpty()) {
            events.missed(closed, missed);
        }
        return true;
    }

    /** @return 닫았으면 참 */
    @Transactional
    public boolean expireIfDue(UUID pollId) {
        Instant now = clock.instant();
        TimePoll poll = polls.lockIfFree(pollId).orElse(null);
        if (poll == null
                || poll.status() != TimePollStatus.CLOSED
                || poll.firstStart().isAfter(now)) {
            return false;
        }
        polls.expire(pollId, now);
        events.expired(poll.expired(now));
        return true;
    }

    /** @return 알렸으면 참 */
    @Transactional
    public boolean nudgeIfDue(UUID pollId) {
        Instant now = clock.instant();
        TimePoll poll = polls.lockIfFree(pollId).orElse(null);
        if (poll == null
                || poll.status() != TimePollStatus.CLOSED
                || !poll.firstStart().isAfter(now)) {
            return false;
        }
        Instant last = poll.nudgedAt() == null ? poll.closedAt() : poll.nudgedAt();
        if (last.plus(NUDGE_INTERVAL).isAfter(now)) {
            return false;
        }
        polls.nudge(pollId, now);
        events.nudged(poll.nudged(now), now);
        return true;
    }
}
