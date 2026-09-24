package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * AI 제안의 처리 상태. 사용자가 확인하기 전까지는 {@code PENDING}이다.
 *
 * <p>{@code REVERTED}는 반영한 취소를 되돌린 제안이다. <b>이미 나가 있는 앱은 이 값을 모른다</b> — 모르는 상태를
 * 대기로 읽어 기록에 "대기 중"을 그린다. 그래서 응답은 이 값을 싣지 않고 {@code REJECTED}로 내보내며, 되돌렸다는
 * 사실은 {@code revertedAt}이 따로 말한다(ScheduleProposalResponse).
 */
public enum ProposalStatus {
    PENDING,
    ACCEPTED,
    REJECTED,
    REVERTED
}
