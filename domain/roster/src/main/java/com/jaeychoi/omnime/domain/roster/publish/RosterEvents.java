package com.jaeychoi.omnime.domain.roster.publish;

/**
 * 근무표에 일어난 일을 받는 곳 — 알림을 보내는 쪽({@code app:api})이 구현한다. 유스케이스는 바꾼 트랜잭션 안에서 부르고, 구현은 커밋된 뒤에
 * 보낸다. 재전송 큐는 없다 — 같은 알림은 열쇠로 막는다.
 */
@FunctionalInterface
public interface RosterEvents {

    RosterEvents NONE = announcement -> {};

    void announce(RosterAnnouncement announcement);
}
