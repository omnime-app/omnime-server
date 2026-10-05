package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * 확인 없이 지나가는 모임 제안을 모임 일정으로 만든다(2026-10-05 연동 모임 서버 설계 8절). 모임 일정은 {@code domain:schedule}의
 * 것이라 {@code app:api}가 채운다 — 만든 사람은 연동한 모임장, 함께할 멤버는 모든 멤버, 참여 요청·알림은 모임 일정 만들기 그대로다.
 */
@FunctionalInterface
public interface TeamProposalApplier {

    /** 모임 일정을 만들 수 없는 조립(시험). 언제나 확인으로 남긴다. */
    TeamProposalApplier NONE = accepted -> false;

    /**
     * 수락된(저장된) 모임 제안으로 모임 일정을 만든다. <b>만들 수 없으면 거짓</b>이다 — 모임이 끝나는 날 뒤에 시작하거나 모임이 더는
     * 진행 중이 아닐 때. 그때 해석은 제안을 "AI가 찾은 일정"에 남겨 멤버가 날짜를 고쳐 만들 수 있게 한다.
     */
    boolean apply(ScheduleProposal accepted);
}
