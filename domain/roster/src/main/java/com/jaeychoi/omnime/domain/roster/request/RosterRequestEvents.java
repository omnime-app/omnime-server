package com.jaeychoi.omnime.domain.roster.request;

import java.time.LocalDate;
import java.util.Collection;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.ask.RosterAsk;

/**
 * 신청 받기의 알림(근무표 서버 설계 6절). 근무표 알림이라 차단 관계를 보지 않는다 — 일의 알림이다. 멤버에게 가는 문구는 남을 싣지 않고,
 * 모임장에게 가는 물어보기 답만 답한 사람의 이름을 싣는다(모임장은 근무를 짜는 사람이라 이름을 본다).
 *
 * <p>같은 알림은 두 번 가지 않는다 — 상태(근무표 상태·마감 하루 전 표시·다시 알리기 표)가 한 번만 부르고, 알림 열쇠가 한 번 더 막는다. 커밋된
 * 뒤에만 보낸다.
 */
public interface RosterRequestEvents {

    /** 신청을 받기 시작했다 — 근무할 멤버(모임장 빼고)에게. */
    void opened(Roster roster, Collection<UUID> recipients);

    /** 마감 하루 전 — 아직 보내지 않은 사람에게. */
    void due(Roster roster, Collection<UUID> recipients);

    /**
     * 받는 중에 모임장이 신청 마감을 다른 값으로 옮겼다 — 근무할 멤버(떠나지 않은, 바꾼 사람 빼고)에게. 이미 낸 사람도 받는다(고칠 시간이
     * 바뀌었다). {@code roster}는 새 마감을 든 근무표이고 그 {@code updatedAt}이 이 바꾸기의 시각이다 — 바꾸기 하나는 한 사람에게 한 번 가고,
     * 같은 값으로 되돌린 다른 바꾸기는 또 간다.
     */
    void deadlineChanged(Roster roster, Collection<UUID> recipients);

    /** 모임장의 "아직 안 한 멤버에게 다시 알리기" — 그날({@code day}) 처음 받는 사람에게. */
    void reminded(Roster roster, LocalDate day, Collection<UUID> recipients);

    /** 물어보기 — 물어본 사람에게. */
    void asked(Roster roster, RosterAsk ask);

    /** 물어보기에 답했다(수락·거절) — 모임장에게. */
    void answered(Roster roster, RosterAsk ask);
}
