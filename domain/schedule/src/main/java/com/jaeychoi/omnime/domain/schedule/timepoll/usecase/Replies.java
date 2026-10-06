package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.util.LinkedHashSet;
import java.util.Set;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;

/** 답을 칸 집합으로 거른다 — 만들기(만든 사람의 답)와 답하기가 같은 규칙을 쓴다. */
final class Replies {

    private Replies() {}

    /**
     * 칸 목록이면 후보 안인지 보고 집합으로, "없어요"면 빈 집합으로.
     *
     * @throws InvalidTimePollException 칸도 "없어요"도 아니거나 둘 다다(ANSWER_INVALID) · 후보 밖 칸(CELL_OUTSIDE)
     */
    static Set<TimePollCell> cellsOf(TimePoll poll, TimePollReply reply) {
        if (reply.none() == !reply.cells().isEmpty()) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.ANSWER_INVALID);
        }
        if (reply.none()) {
            return Set.of();
        }
        Set<TimePollCell> offered = poll.candidateSet();
        Set<TimePollCell> cells = new LinkedHashSet<>(reply.cells());
        if (!offered.containsAll(cells)) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.CELL_OUTSIDE);
        }
        return cells;
    }

    static TimePollAnswer answerOf(TimePollReply reply) {
        return reply.none() ? TimePollAnswer.NONE : TimePollAnswer.AVAILABLE;
    }
}
