package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollLastAnswerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 되는 시간을 고른다(설계 4절 ②, {@code PUT /v1/time-polls/{pollId}/answer}). 모으는 중일 때만, 물어본 사람만 답한다. 답은 통째로
 * 갈아 끼운다 — 칸 목록이거나 "되는 때가 없어요"다. 마감 전까지 몇 번이고 고칠 수 있다.
 *
 * <p>투표 행을 잠그고 다시 읽은 뒤 판단한다. 이 답으로 아직 고르지 않은 사람이 0이 되면 <b>같은 트랜잭션에서</b> 모두 골라
 * 마감하고 커밋 뒤 만든 사람에게 알린다(ALL_ANSWERED, {@link TeamTimePollEvents#allAnswered}) — 마지막 답과 지금 마감이 같이 와도 투표 행 하나에서 줄을 서므로 마감은 한 번만 일어난다.
 */
public class AnswerTimePoll {

    private final TimePolls polls;
    private final TeamTimePollEvents events;
    private final Clock clock;

    public AnswerTimePoll(TimePolls polls, TeamTimePollEvents events, Clock clock) {
        this.polls = polls;
        this.events = events;
        this.clock = clock;
    }

    /**
     * @return 답한 뒤의 투표(마지막 답이었으면 마감한 모습)
     * @throws TimePollNotFoundException 투표가 없거나 물어본 사람이 아니다(404)
     * @throws TimePollClosedException 모으는 중이 아니다(409)
     * @throws InvalidTimePollException 칸도 "없어요"도 아니다(ANSWER_INVALID) · 후보 밖 칸(CELL_OUTSIDE)(400)
     */
    @Transactional
    public TimePoll answer(UUID userId, UUID pollId, TimePollReply reply) {
        return answer(userId, pollId, reply, false);
    }

    /**
     * 답하되 <b>마지막 답이면 쓰지 않는다</b> — Omni가 바로 보내는 답(2026-10-29). 마지막 답인지는 투표 행을 잠근 뒤에 본다 — 잠그기 전에
     * 보면 그사이 다른 사람이 답해 내 답이 마지막이 될 수 있다.
     *
     * @throws TimePollLastAnswerException 아직 고르지 않은 다른 사람이 없다 — 이 답으로 마감된다
     */
    @Transactional
    public TimePoll answerUnlessLast(UUID userId, UUID pollId, TimePollReply reply) {
        return answer(userId, pollId, reply, true);
    }

    private TimePoll answer(UUID userId, UUID pollId, TimePollReply reply, boolean refuseLast) {
        TimePoll poll = polls.lock(pollId).orElseThrow(() -> new TimePollNotFoundException(pollId));
        List<TimePollMember> members = polls.membersOf(pollId);
        if (members.stream().noneMatch(member -> member.userId().equals(userId))) {
            throw new TimePollNotFoundException(pollId);
        }
        if (!poll.isOpen()) {
            throw new TimePollClosedException(pollId, poll.status());
        }
        Set<TimePollCell> cells = Replies.cellsOf(poll, reply);
        boolean othersPending = members.stream()
                .anyMatch(member -> member.pending() && !member.userId().equals(userId));
        if (refuseLast && !othersPending) {
            throw new TimePollLastAnswerException(pollId);
        }
        Instant now = clock.instant();
        polls.answer(pollId, userId, Replies.answerOf(reply), cells, now);
        if (othersPending) {
            return poll;
        }
        polls.close(pollId, TimePollCloseReason.ALL_ANSWERED, now);
        TimePoll closed = poll.closed(TimePollCloseReason.ALL_ANSWERED, now);
        events.allAnswered(closed);
        return closed;
    }
}
