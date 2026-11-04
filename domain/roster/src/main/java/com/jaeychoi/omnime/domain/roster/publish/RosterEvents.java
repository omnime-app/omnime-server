package com.jaeychoi.omnime.domain.roster.publish;

/**
 * 근무표에 일어난 일을 받는 곳 — 알림을 보내는 쪽({@code app:api})이 구현한다. 유스케이스는 바꾼 트랜잭션 안에서 부르고, 구현은 커밋된 뒤에
 * 보낸다. 재전송 큐는 없다 — 같은 알림은 열쇠로 막는다.
 */
@FunctionalInterface
public interface RosterEvents {

    RosterEvents NONE = announcement -> {};

    void announce(RosterAnnouncement announcement);

    /** 근무할 멤버가 모임을 떠나 빈 근무가 생겼다 — 모임장에게. 알림을 잇지 않은 조립은 아무것도 하지 않는다. */
    default void memberLeft(RosterMemberLeft left) {}

    /** 게시된 근무표의 임시 멤버를 회원으로 전환해 그 회원에게 앞으로 근무가 생겼다 — 그 회원에게 한 번. 잇지 않은 조립은 아무것도 하지 않는다. */
    default void guestConverted(RosterGuestConverted converted) {}
}
