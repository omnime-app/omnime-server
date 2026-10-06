package com.jaeychoi.omnime.domain.schedule.timepoll.port;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;

/**
 * 시간 투표에 일어난 일을 받는 곳 — 알림을 보내는 쪽({@code app:api})이 구현한다. 유스케이스는 바꾼 트랜잭션 안에서 부르고, 구현은
 * 커밋된 뒤에 보낸다. 받는 사람을 고르는 일(만든 사람 빼기)도 구현의 몫이다.
 */
public interface TeamTimePollEvents {

    /** 아무에게도 알리지 않는다. 알림을 잇지 않은 조립과 시험에 쓴다. */
    TeamTimePollEvents NONE = new TeamTimePollEvents() {
        @Override
        public void asked(TimePoll poll, List<UUID> askedUserIds) {}

        @Override
        public void allAnswered(TimePoll poll) {}

        @Override
        public void missed(TimePoll poll, List<UUID> missedUserIds) {}

        @Override
        public void reminded(TimePoll poll, List<UUID> pendingUserIds, Instant at) {}

        @Override
        public void decided(TimePoll poll, Schedule schedule, List<UUID> askedUserIds) {}

        @Override
        public void canceled(TimePoll poll, List<UUID> askedUserIds) {}

        @Override
        public void deadlinePassed(TimePoll poll) {}

        @Override
        public void nudged(TimePoll poll, Instant at) {}

        @Override
        public void expired(TimePoll poll) {}
    };

    /** 되는 시간을 물었다 — 물어본 사람마다(만든 사람 포함해 넘긴다, 구현이 뺀다). */
    void asked(TimePoll poll, List<UUID> askedUserIds);

    /** 물어본 사람이 모두 골라 마감했다 — 만든 사람에게. */
    void allAnswered(TimePoll poll);

    /** 고르지 않은 채 마감했다 — 그 사람들에게(불참으로 셌다). */
    void missed(TimePoll poll, List<UUID> missedUserIds);

    /** 만든 사람이 다시 알렸다 — 아직 고르지 않은 사람에게. 하루 한 번이라 알린 때가 단위다. */
    void reminded(TimePoll poll, List<UUID> pendingUserIds, Instant at);

    /** 정해 일정을 만들었다 — 물어본 사람 모두(불참이 된 사람 포함, 만든 사람 포함해 넘긴다, 구현이 뺀다). */
    void decided(TimePoll poll, Schedule schedule, List<UUID> askedUserIds);

    /** 만든 사람이 그만 모았다 — 물어본 사람 모두(만든 사람 포함해 넘긴다, 구현이 뺀다). */
    void canceled(TimePoll poll, List<UUID> askedUserIds);

    /** 마감 시각이 지나 마감했다 — 만든 사람에게. 고르지 않은 사람에게는 {@link #missed}가 따로 간다. */
    void deadlinePassed(TimePoll poll);

    /** 마감했는데 아직 정하지 않았다 — 만든 사람에게 하루 한 번. 하루 한 번이라 알린 때가 단위다. */
    void nudged(TimePoll poll, Instant at);

    /** 첫 후보가 시작할 때까지 정하지 않아 닫았다 — 만든 사람에게. */
    void expired(TimePoll poll);
}
