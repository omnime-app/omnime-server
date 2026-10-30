package com.jaeychoi.omnime.domain.roster.swap;

import com.jaeychoi.omnime.domain.roster.Roster;

/**
 * 근무 바꾸기에 일어난 일을 받는 곳 — 알림을 보내는 쪽({@code app:api})이 구현한다(근무 바꾸기 서버 설계 6절). 유스케이스는 바꾼 트랜잭션
 * 안에서 부르고, 구현은 커밋된 뒤에 보낸다. 같은 일은 두 번 가지 않는다 — 상태가 한 번만 바뀌고 열쇠({@code
 * team:roster-swap:{swapId}:{event}:{user}})가 한 번 더 막는다. 받는 사람·문구는 구현의 몫이다(화면 기획 5절).
 *
 * <p>지금 조립은 {@link #NONE}이다 — 알림 문구·열쇠·마감 정기 작업은 다음 단계(PR 3)가 붙인다.
 */
public interface RosterSwapEvents {

    RosterSwapEvents NONE = new RosterSwapEvents() {};

    /** 요청을 만들었다 — 상대에게 "민지님이 근무를 바꾸자고 해요." */
    default void requested(Roster roster, RosterSwap swap) {}

    /** 상대가 수락해 모임장의 승인을 기다린다 — 요청한 사람에게 "수락했어요", 모임장에게 "승인을 기다려요". */
    default void awaitingApproval(Roster roster, RosterSwap swap) {}

    /**
     * 반영됐다 — 두 사람과 모임장에게(W5). {@link RosterSwap#draftKept()}면 모임장에게 "근무 바꾸기가 반영됐는데 초안의 같은 칸은 그대로
     * 뒀어요"를 더한다(W1).
     */
    default void applied(Roster roster, RosterSwap swap) {}

    /** 닫혔다 — 거절(DECLINED·REJECTED)·취소·마감·STALE. {@code by}는 닫은 사람(정기 작업·근무표 정리면 비어 있다). */
    default void closed(Roster roster, RosterSwap swap, java.util.UUID by) {}
}
