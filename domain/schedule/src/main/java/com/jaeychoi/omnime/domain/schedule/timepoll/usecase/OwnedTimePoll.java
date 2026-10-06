package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAlreadyDecidedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TimePolls;

/**
 * 만든 사람만 하는 일의 문(설계 6절) — 투표 행을 잠그고 다시 읽은 뒤, 없거나 물어본 사람이 아니면 404, 물어본 사람이지만 만든 사람이
 * 아니면 403이다. 상태 문도 여기 모은다 — 정한 투표는 늘 {@link TimePollAlreadyDecidedException}이다.
 *
 * @param members 물어본 사람 전부(만든 사람 먼저)
 */
record OwnedTimePoll(TimePoll poll, List<TimePollMember> members) {

    /**
     * @throws TimePollNotFoundException 없거나 물어본 사람이 아니다(404)
     * @throws TimePollNotOwnerException 만든 사람이 아니다(403)
     */
    static OwnedTimePoll lock(TimePolls polls, UUID userId, UUID pollId) {
        TimePoll poll = polls.lock(pollId).orElseThrow(() -> new TimePollNotFoundException(pollId));
        List<TimePollMember> members = polls.membersOf(pollId);
        if (members.stream().noneMatch(member -> member.userId().equals(userId))) {
            throw new TimePollNotFoundException(pollId);
        }
        if (!poll.createdBy().equals(userId)) {
            throw new TimePollNotOwnerException(pollId);
        }
        return new OwnedTimePoll(poll, members);
    }

    /** 모으는 중이어야 한다 — 지금 마감·마감 시각·다시 알리기. */
    OwnedTimePoll requireOpen() {
        requireNotDecided();
        if (!poll.isOpen()) {
            throw new TimePollClosedException(poll.id(), poll.status());
        }
        return this;
    }

    /** 마감했고 아직 정하지 않았어야 한다 — 정하기. */
    OwnedTimePoll requireClosed() {
        requireNotDecided();
        if (poll.isOpen()) {
            throw new TimePollNotClosedException(poll.id());
        }
        if (poll.status() != TimePollStatus.CLOSED) {
            throw new TimePollClosedException(poll.id(), poll.status());
        }
        return this;
    }

    /** 모으는 중이거나 마감이어야 한다 — 그만 모으기. */
    OwnedTimePoll requireLive() {
        requireNotDecided();
        if (poll.status() != TimePollStatus.OPEN && poll.status() != TimePollStatus.CLOSED) {
            throw new TimePollClosedException(poll.id(), poll.status());
        }
        return this;
    }

    /** 만든 사람을 뺀 물어본 사람. */
    List<UUID> others() {
        return members.stream()
                .map(TimePollMember::userId)
                .filter(user -> !user.equals(poll.createdBy()))
                .toList();
    }

    /** 아직 고르지 않은 사람. */
    List<UUID> pending() {
        return members.stream()
                .filter(TimePollMember::pending)
                .map(TimePollMember::userId)
                .toList();
    }

    private void requireNotDecided() {
        if (poll.status() == TimePollStatus.DECIDED) {
            throw new TimePollAlreadyDecidedException(poll.id(), poll.scheduleId());
        }
    }
}
