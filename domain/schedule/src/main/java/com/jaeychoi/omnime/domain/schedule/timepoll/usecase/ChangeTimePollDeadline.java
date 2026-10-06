package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 마감 시각을 바꾼다({@code PATCH /v1/time-polls/{pollId}}). 만든 사람만, 모으는 중일 때만. 새 마감은 지금보다 뒤, 첫 후보 시작보다
 * 앞이다. 날짜·시간은 바꾸지 않는다 — 바꾸려면 그만두고 새로 묻는다. 알림은 없다.
 */
public class ChangeTimePollDeadline {

    private final TimePolls polls;
    private final Clock clock;

    public ChangeTimePollDeadline(TimePolls polls, Clock clock) {
        this.polls = polls;
        this.clock = clock;
    }

    /**
     * @throws TimePollNotFoundException 없거나 물어본 사람이 아니다(404)
     * @throws TimePollNotOwnerException 만든 사람이 아니다(403)
     * @throws TimePollAlreadyDecidedException 이미 정했다(409)
     * @throws TimePollClosedException 모으는 중이 아니다(409)
     * @throws InvalidTimePollException 마감이 지금과 첫 후보 시작 사이가 아니다(DEADLINE_INVALID, 400)
     */
    @Transactional
    public TimePoll change(UUID userId, UUID pollId, Instant deadlineAt) {
        OwnedTimePoll owned = OwnedTimePoll.lock(polls, userId, pollId).requireOpen();
        Instant now = clock.instant();
        TimePoll changed = owned.poll().rescheduled(deadlineAt, now);
        polls.changeDeadline(pollId, changed.deadlineAt(), now);
        return changed;
    }
}
