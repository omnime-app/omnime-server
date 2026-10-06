package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 그만 모은다(설계 2절 OPEN·CLOSED → CANCELED, {@code DELETE /v1/time-polls/{pollId}}). 만든 사람만. 기록은 지우지 않는다 — 모임
 * 화면에 하루 동안 "닫힘"으로 남는다(정함 Q-S3). 커밋 뒤 만든 사람을 뺀 물어본 사람에게 알린다({@link TeamTimePollEvents#canceled}).
 */
public class CancelTimePoll {

    private final TimePolls polls;
    private final TeamTimePollEvents events;
    private final Clock clock;

    public CancelTimePoll(TimePolls polls, TeamTimePollEvents events, Clock clock) {
        this.polls = polls;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @throws TimePollNotFoundException 없거나 물어본 사람이 아니다(404)
     * @throws TimePollNotOwnerException 만든 사람이 아니다(403)
     * @throws TimePollAlreadyDecidedException 이미 정했다(409)
     * @throws TimePollClosedException 이미 그만뒀거나 닫혔다(409)
     */
    @Transactional
    public TimePoll cancel(UUID userId, UUID pollId) {
        OwnedTimePoll owned = OwnedTimePoll.lock(polls, userId, pollId).requireLive();
        Instant now = clock.instant();
        polls.cancel(pollId, now);
        TimePoll canceled = owned.poll().canceled(now);
        events.canceled(
                canceled, owned.members().stream().map(TimePollMember::userId).toList());
        return canceled;
    }
}
