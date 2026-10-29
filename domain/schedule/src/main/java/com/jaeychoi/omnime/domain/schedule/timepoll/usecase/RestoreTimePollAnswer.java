package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 내 답을 앞의 답으로 되돌린다 — Omni가 바로 보낸 답의 [되돌리기](2026-10-29). 앞에 답이 없었으면 아직 고르지 않은 상태로 돌린다.
 * 모으는 중일 때만, 물어본 사람만이다.
 *
 * <p><b>마감하지 않는다.</b> 앞의 답으로 돌리는 것이라 아직 고르지 않은 사람은 그대로이거나 하나 는다 — 이 답으로 모두 고른 상태가 되는
 * 일은 없다(그랬다면 앞의 답을 냈을 때 이미 마감했다). 알림도 없다.
 */
public class RestoreTimePollAnswer {

    private final TimePolls polls;
    private final Clock clock;

    public RestoreTimePollAnswer(TimePolls polls, Clock clock) {
        this.polls = polls;
        this.clock = clock;
    }

    /**
     * @param previous 앞의 답. 비어 있으면 고르지 않은 상태로 돌린다
     * @throws TimePollNotFoundException 투표가 없거나 물어본 사람이 아니다(404)
     * @throws TimePollClosedException 그사이 마감했다(409)
     */
    @Transactional
    public void restore(UUID userId, UUID pollId, Optional<TimePollReply> previous) {
        TimePoll poll = polls.lock(pollId).orElseThrow(() -> new TimePollNotFoundException(pollId));
        List<TimePollMember> members = polls.membersOf(pollId);
        if (members.stream().noneMatch(member -> member.userId().equals(userId))) {
            throw new TimePollNotFoundException(pollId);
        }
        if (!poll.isOpen()) {
            throw new TimePollClosedException(pollId, poll.status());
        }
        if (previous.isEmpty()) {
            polls.answer(pollId, userId, TimePollAnswer.PENDING, Set.of(), clock.instant());
            return;
        }
        Set<TimePollCell> cells = Replies.cellsOf(poll, previous.get());
        polls.answer(pollId, userId, Replies.answerOf(previous.get()), cells, clock.instant());
    }
}
