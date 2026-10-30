package com.jaeychoi.omnime.domain.roster.swap;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.roster.Roster;

/**
 * 근무 바꾸기에 일어난 일을 받는 곳 — 알림을 보내는 쪽({@code app:api})이 구현한다(근무 바꾸기 서버 설계 6절). 유스케이스는 바꾼 트랜잭션
 * 안에서 부르고, 구현은 커밋된 뒤에 보낸다. 같은 일은 두 번 가지 않는다 — 상태가 한 번만 바뀌고 열쇠({@code
 * team:roster-swap:{swapId}:{event}:{user}})가 한 번 더 막는다. 받는 사람·문구는 구현의 몫이다(화면 기획 5절).
 *
 * <p>{@link #NONE}은 알림을 모르는 조립(시험)이다.
 */
public interface RosterSwapEvents {

    RosterSwapEvents NONE = new RosterSwapEvents() {};

    /** 맞교환·넘기기 요청을 만들었다 — 상대에게 "민지님이 근무를 바꾸자고 해요." */
    default void requested(Roster roster, RosterSwap swap) {}

    /**
     * 대신할 사람 찾기를 만들었다 — 물은 사람 모두에게 "12월 12일(토) 오픈을 맡아 줄 수 있나요?"(열쇠 {@code
     * team:roster-swap:{swapId}:invite:{user}}). {@link #requested}는 부르지 않는다.
     */
    default void invited(Roster roster, RosterSwap swap, List<UUID> invitees) {}

    /**
     * 대신할 사람 찾기를 한 사람이 맡았다. 다른 물은 사람에게는 알림이 없다(열면 "다른 멤버가 맡았어요"). <b>이어서 늘</b> 같은 트랜잭션에서 승인을
     * 기다리면 {@link #awaitingApproval}, 바로 반영되면 {@link #applied}가 따른다 — 요청한 사람이 받을 "준호님이 맡기로 했어요."는 그쪽이
     * 보낸다(바로 반영되면 "근무가 넘어갔어요" 하나만). 같은 순간에 두 통이 가지 않게.
     */
    default void taken(Roster roster, RosterSwap swap) {}

    /** 상대가 수락해 모임장의 승인을 기다린다 — 요청한 사람에게 "수락했어요", 모임장에게 "승인을 기다려요". */
    default void awaitingApproval(Roster roster, RosterSwap swap) {}

    /**
     * 반영됐다 — 두 사람과 모임장에게(W5). {@link RosterSwap#draftKept()}면 모임장에게 "근무 바꾸기가 반영됐는데 초안의 같은 칸은 그대로
     * 뒀어요"를 더한다(W1).
     */
    default void applied(Roster roster, RosterSwap swap) {}

    /**
     * 대신할 사람 찾기에 물은 사람이 모두 "어려워요"라고 해 DECLINED로 닫았다 — 요청한 사람에게 "대신할 사람을 찾지 못했어요. 근무는 그대로예요."
     * {@link #closed}는 부르지 않는다.
     */
    default void allDeclined(Roster roster, RosterSwap swap) {}

    /**
     * 아무도 맡지 않은 대신할 사람 찾기에서 요청한 사람이 모임장에게 알렸다 — 모임장에게 "민지님이 12월 12일(토) 오픈을 대신할 사람을 찾지 못했어요."
     * (열쇠 {@code team:roster-swap:{swapId}:owner-alert:{user}}). 한 요청에 한 번뿐이다({@link RosterSwap#ownerAlertedAt()}).
     */
    default void ownerAlerted(Roster roster, RosterSwap swap) {}

    /** 닫혔다 — 거절(DECLINED·REJECTED)·취소·마감·STALE. {@code by}는 닫은 사람(정기 작업·근무표 정리면 비어 있다). */
    default void closed(Roster roster, RosterSwap swap, UUID by) {}

    /**
     * 대신할 사람 찾기에 물을 사람이 0명이라 요청이 생기지 않은 근무에서 요청한 사람이 모임장에게 알렸다(화면 2-2 ①) — 모임장에게 "민지님이 12월
     * 12일(토) 오픈을 대신할 사람을 찾고 있어요."(열쇠 {@code team:roster-swap-call:{rosterId}:{user}:{date}:{shift}}). 한 사람의 한 근무에
     * 한 번뿐이다({@link RosterSwaps#markOwnerAlerted}).
     */
    default void shiftOwnerAlerted(Roster roster, UUID requesterId, LocalDate date, String shiftId) {}
}
