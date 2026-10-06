package com.jaeychoi.omnime.domain.schedule.team.poll;

import java.util.List;
import java.util.UUID;

/**
 * 시간 투표에 일어난 일을 받는 곳 — 알림을 보내는 쪽({@code app:api})이 구현한다. 유스케이스는 바꾼 트랜잭션 안에서 부르고, 구현은
 * 커밋된 뒤에 보낸다. 받는 사람을 고르는 일(만든 사람 빼기)도 구현의 몫이다.
 */
public interface TeamTimePollEvents {

    /** 아무에게도 알리지 않는다. 알림을 잇지 않은 조립과 시험에 쓴다. */
    TeamTimePollEvents NONE = (poll, askedUserIds) -> {};

    /** 되는 시간을 물었다 — 물어본 사람마다(만든 사람 포함해 넘긴다, 구현이 뺀다). */
    void asked(TimePoll poll, List<UUID> askedUserIds);
}
