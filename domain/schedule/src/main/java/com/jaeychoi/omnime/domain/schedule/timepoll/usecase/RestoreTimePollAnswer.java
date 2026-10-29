package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAnswerChangedException;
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
 * <p><b>되돌리려는 답이 지금 내 답일 때만이다</b> — 그사이 다시 답했으면 돌리지 않는다(나중의 답을 덮는다).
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
     * @param sent 되돌리려는 답 — 지금 내 답이 이것이어야 돌린다
     * @param previous 앞의 답. 비어 있으면 고르지 않은 상태로 돌린다
     * @throws TimePollNotFoundException 투표가 없거나 물어본 사람이 아니다(404)
     * @throws TimePollClosedException 그사이 마감했다(409)
     * @throws TimePollAnswerChangedException 그사이 다시 답했다 — 돌리면 나중의 답을 덮는다
     */
    @Transactional
    public void restore(UUID userId, UUID pollId, TimePollReply sent, Optional<TimePollReply> previous) {
        TimePoll poll = polls.lock(pollId).orElseThrow(() -> new TimePollNotFoundException(pollId));
        List<TimePollMember> members = polls.membersOf(pollId);
        if (members.stream().noneMatch(member -> member.userId().equals(userId))) {
            throw new TimePollNotFoundException(pollId);
        }
        if (!poll.isOpen()) {
            throw new TimePollClosedException(pollId, poll.status());
        }
        if (!stillMine(poll, members, userId, sent)) {
            throw new TimePollAnswerChangedException(pollId);
        }
        if (previous.isEmpty()) {
            polls.answer(pollId, userId, TimePollAnswer.PENDING, Set.of(), clock.instant());
            return;
        }
        Set<TimePollCell> cells = Replies.cellsOf(poll, previous.get());
        polls.answer(pollId, userId, Replies.answerOf(previous.get()), cells, clock.instant());
    }

    /** 지금 내 답이 되돌리려는 답과 같은가 — 답의 종류와 칠한 칸이 같다. 잠근 뒤에 본다. */
    private boolean stillMine(TimePoll poll, List<TimePollMember> members, UUID userId, TimePollReply sent) {
        TimePollAnswer now = members.stream()
                .filter(member -> member.userId().equals(userId))
                .map(TimePollMember::answer)
                .findFirst()
                .orElse(TimePollAnswer.PENDING);
        if (now != Replies.answerOf(sent)) {
            return false;
        }
        Set<TimePollCell> painted = polls.cellsOf(poll.id()).getOrDefault(userId, Set.of());
        try {
            return painted.equals(Replies.cellsOf(poll, sent));
        } catch (InvalidTimePollException outside) {
            // 보낸 칸이 이제 후보가 아니다 — 그사이 후보가 바뀌었다.
            return false;
        }
    }
}
