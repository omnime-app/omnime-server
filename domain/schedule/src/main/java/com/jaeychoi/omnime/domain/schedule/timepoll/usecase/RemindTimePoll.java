package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollRemindTooSoonException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 아직 고르지 않은 사람에게 다시 알린다({@code POST /v1/time-polls/{pollId}/remind}). 만든 사람만, 모으는 중일 때만, 하루 한 번.
 * 알린 때를 적고 커밋 뒤 보낸다({@link TeamTimePollEvents#reminded}).
 *
 * <p>모으는 중이면 고르지 않은 사람이 늘 있다 — 마지막 답이 같은 트랜잭션에서 마감하기 때문이다. 그래도 아무도 없으면 아무것도 적지
 * 않고 그대로 돌려준다(200, 오류로 막지 않는다).
 */
public class RemindTimePoll {

    /** 다시 알리기 사이의 최소 간격. */
    public static final Duration INTERVAL = Duration.ofHours(24);

    private final TimePolls polls;
    private final TeamTimePollEvents events;
    private final Clock clock;

    public RemindTimePoll(TimePolls polls, TeamTimePollEvents events, Clock clock) {
        this.polls = polls;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @return 알린 뒤의 투표
     * @throws TimePollNotFoundException 없거나 물어본 사람이 아니다(404)
     * @throws TimePollNotOwnerException 만든 사람이 아니다(403)
     * @throws TimePollAlreadyDecidedException 이미 정했다(409)
     * @throws TimePollClosedException 모으는 중이 아니다(409)
     * @throws TimePollRemindTooSoonException 하루가 지나지 않았다(409)
     */
    @Transactional
    public TimePoll remind(UUID userId, UUID pollId) {
        OwnedTimePoll owned = OwnedTimePoll.lock(polls, userId, pollId).requireOpen();
        TimePoll poll = owned.poll();
        Instant now = clock.instant();
        nextAt(poll).filter(now::isBefore).ifPresent(next -> {
            throw new TimePollRemindTooSoonException(pollId, next);
        });
        List<UUID> pending = owned.pending();
        if (pending.isEmpty()) {
            return poll;
        }
        polls.remind(pollId, now);
        TimePoll reminded = poll.reminded(now);
        events.reminded(reminded, pending, now);
        return reminded;
    }

    /** 다음에 다시 알릴 수 있는 때. 알린 적 없으면 비어 있다(지금 된다). */
    public static Optional<Instant> nextAt(TimePoll poll) {
        return Optional.ofNullable(poll.remindedAt()).map(at -> at.plus(INTERVAL));
    }
}
