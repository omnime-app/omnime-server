package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 지금 마감한다(설계 2절 OPEN → CLOSED(EARLY), {@code POST /v1/time-polls/{pollId}/close}). 만든 사람만, 모으는 중일 때만. 아직
 * 고르지 않은 사람은 불참으로 세고, 커밋 뒤 그 사람들에게 알린다({@link TeamTimePollEvents#missed}).
 *
 * <p>투표 행을 잠그고 다시 읽은 뒤 판단한다 — 마지막 답과 지금 마감이 같이 와도 마감은 한 번만 일어난다.
 */
public class CloseTimePoll {

    private final TimePolls polls;
    private final TeamTimePollEvents events;
    private final Clock clock;

    public CloseTimePoll(TimePolls polls, TeamTimePollEvents events, Clock clock) {
        this.polls = polls;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @return 마감한 투표
     * @throws TimePollNotFoundException 없거나 물어본 사람이 아니다(404)
     * @throws TimePollNotOwnerException 만든 사람이 아니다(403)
     * @throws TimePollAlreadyDecidedException 이미 정했다(409)
     * @throws TimePollClosedException 모으는 중이 아니다(409)
     */
    @Transactional
    public TimePoll close(UUID userId, UUID pollId) {
        OwnedTimePoll owned = OwnedTimePoll.lock(polls, userId, pollId).requireOpen();
        Instant now = clock.instant();
        polls.close(pollId, TimePollCloseReason.EARLY, now);
        TimePoll closed = owned.poll().closed(TimePollCloseReason.EARLY, now);
        List<UUID> missed = owned.pending();
        if (!missed.isEmpty()) {
            events.missed(closed, missed);
        }
        return closed;
    }
}
