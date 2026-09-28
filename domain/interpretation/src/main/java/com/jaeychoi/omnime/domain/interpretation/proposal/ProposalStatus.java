package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * AI 제안의 처리 상태. 사용자가 확인하기 전까지는 {@code PENDING}이다.
 *
 * <p>{@code REVERTED}는 반영한 취소를 되돌린 제안이다. <b>이미 나가 있는 앱은 이 값을 모른다</b> — 모르는 상태를
 * 대기로 읽어 기록에 "대기 중"을 그린다. 그래서 응답은 이 값을 싣지 않고 {@code REJECTED}로 내보내며, 되돌렸다는
 * 사실은 {@code revertedAt}이 따로 말한다(ScheduleProposalResponse).
 *
 * <p>{@code CORRECTED}는 <b>대기 중인 새 일정 제안을 대화에서 고쳐 말해</b>("아니 4시로") 고친 제안이 새로 생긴 옛 제안이다.
 * 고친 제안의 id를 {@link ScheduleProposal#correctedById}로 든다. 대기가 아니므로 수락·무시할 수 없고(다른 끝난 상태와 같은
 * 409), 대기 목록에도 나오지 않는다. 대화에는 남는다 — 앱이 "고쳐졌어요"로 접는다.
 */
public enum ProposalStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    REVERTED,
    CORRECTED
}
