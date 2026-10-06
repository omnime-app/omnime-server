package com.jaeychoi.omnime.domain.schedule.team;

import java.util.Collection;
import java.util.Optional;

/**
 * 모임 일정에서 이 사람의 자리. 서버가 정하고 앱은 이 한 칸으로 버튼을 그린다(설계 3절). 개인 캘린더에 들어가는 것은 일정 주인과
 * 멤버뿐이고, 나머지는 멤버 줄이 없어 상세로만 본다(보기만).
 */
public enum MyPlace {
    /** 일정 주인 — 만든 사람 또는 넘겨받은 관리자. */
    CREATOR,
    /** 멤버 — 고치기·빠지기·다시 묻기 답. */
    PARTICIPANT,
    /** 참여 요청을 받고 아직 답하지 않았다. */
    INVITED,
    /** 참여 요청에 못 간다고 했거나 답 없이 닫혔다 — "참여로 바꾸기"가 열려 있다. */
    DECLINED,
    /** 참여를 신청하고 기다린다. */
    APPLIED,
    /** 요청도 멤버도 아니고, 신청을 받는 일정이며, 신청이 거절된 적 없다. */
    CAN_APPLY,
    /** 신청이 거절됐다 — 다시 신청하지 못한다. */
    APPLY_DECLINED,
    /** 모임장인데 위 어디에도 없다(신청을 받지 않는 일정 포함). */
    VIEW_ONLY,
    /** 멤버 모두의 일정(기념일)을 내 캘린더에서 뺐다 — "내 캘린더에 넣기"로 다시 참여자가 된다. */
    REMOVED;

    /** 개인 캘린더(목록)에 들어가는 자리인가 — 일정 주인과 멤버뿐이다. */
    public boolean inCalendar() {
        return this == CREATOR || this == PARTICIPANT;
    }

    /**
     * 자리를 정한다. 비어 있으면 이 사람에게 보이지 않는 일정이다(상세 404, 목록에 없음).
     *
     * <p>차례: 주인 → 멤버 → (멤버이 아니면 보이지 않음) → 참여 요청(기다림·거절·만료) → 참여 신청(기다림·거절) → 신청 받는 일정이면
     * 신청 가능 → 모임장이면 보기만 → 보이지 않음. 받아들인 요청·신청인데 멤버가 아니거나(나갔다) 취소·만료된 신청은 없는 것으로 친다 —
     * 나간 사람은 다시 신청할 수 있다.
     *
     * @param owner 일정 주인인가
     * @param member 일정 멤버 줄이 있는가
     * @param teamRole 지금 이 모임의 자리. 멤버이 아니면 비어 있다
     * @param applyOpen 이 일정이 신청을 받는가
     * @param requests 이 사람의 이 일정 응답 줄 전부. 다시 묻기는 자리를 정하지 않는다
     */
    public static Optional<MyPlace> decide(
            boolean owner,
            boolean member,
            Optional<TeamMemberRole> teamRole,
            boolean applyOpen,
            Collection<TeamScheduleRequest> requests) {
        return decide(owner, member, teamRole, applyOpen, requests, false);
    }

    /**
     * {@code wholeTeam}이면 멤버 모두의 일정(기념일)이다 — 요청·신청이 없고 멤버이면 모두 참여자다. 참여자가 아닌 멤버은 스스로 뺀
     * 사람이라 {@link #REMOVED}다.
     */
    public static Optional<MyPlace> decide(
            boolean owner,
            boolean member,
            Optional<TeamMemberRole> teamRole,
            boolean applyOpen,
            Collection<TeamScheduleRequest> requests,
            boolean wholeTeam) {
        if (owner) {
            return Optional.of(CREATOR);
        }
        if (member) {
            return Optional.of(PARTICIPANT);
        }
        if (teamRole.isEmpty()) {
            return Optional.empty();
        }
        if (wholeTeam) {
            return Optional.of(REMOVED);
        }
        Optional<TeamRequestStatus> invite = statusOf(requests, TeamRequestKind.INVITE);
        if (invite.isPresent()) {
            switch (invite.get()) {
                case PENDING -> {
                    return Optional.of(INVITED);
                }
                case DECLINED, EXPIRED -> {
                    return Optional.of(DECLINED);
                }
                case ACCEPTED, CANCELED -> {
                    // 받아들였다가 나갔거나 모임을 나갔다 들어왔다 — 요청이 없는 사람과 같다.
                }
            }
        }
        Optional<TeamRequestStatus> apply = statusOf(requests, TeamRequestKind.APPLY);
        if (apply.isPresent()) {
            switch (apply.get()) {
                case PENDING -> {
                    return Optional.of(APPLIED);
                }
                case DECLINED -> {
                    return Optional.of(APPLY_DECLINED);
                }
                case ACCEPTED, CANCELED, EXPIRED -> {
                    // 받은 뒤 나갔거나, 스스로 취소했거나, 일정이 지나 닫혔다 — 다시 신청할 수 있다.
                }
            }
        }
        if (applyOpen) {
            return Optional.of(CAN_APPLY);
        }
        if (teamRole.get() == TeamMemberRole.OWNER) {
            return Optional.of(VIEW_ONLY);
        }
        return Optional.empty();
    }

    private static Optional<TeamRequestStatus> statusOf(
            Collection<TeamScheduleRequest> requests, TeamRequestKind kind) {
        return requests.stream()
                .filter(request -> request.kind() == kind)
                .map(TeamScheduleRequest::status)
                .findFirst();
    }
}
