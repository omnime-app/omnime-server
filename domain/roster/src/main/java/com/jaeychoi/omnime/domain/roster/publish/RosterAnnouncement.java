package com.jaeychoi.omnime.domain.roster.publish;

import java.util.List;
import java.util.UUID;

/**
 * 근무표 하나의 한 revision이 사람들에게 알릴 것. 알림의 중복 막기 열쇠는 {@code roster:{id}:rev:{revision}:{user}}다 — 게시를 다시
 * 불러도, 멤버 빼기와 그 revision의 게시가 같은 사람에게 둘 다 알려도 한 통이다.
 *
 * @param actorId 게시한 사람(모임장). 그 사람에게는 알리지 않는다
 */
public record RosterAnnouncement(
        UUID rosterId, UUID teamId, String title, int revision, UUID actorId, List<RosterNotice> notices) {

    public RosterAnnouncement {
        notices = List.copyOf(notices);
    }
}
