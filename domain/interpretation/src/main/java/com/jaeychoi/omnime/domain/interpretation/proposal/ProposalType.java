package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * AI 제안이 요청하는 조치. <b>무엇을 하자는 제안인가</b>만 담는다.
 *
 * <p>왜 사용자에게 묻는지는 {@link ProposalReviewReason}이 따로 든다. 예전에는 신뢰도 미달이 이 값을
 * {@code NEEDS_REVIEW}로 덮어써서 그 제안이 원래 생성이었는지 취소였는지가 사라졌다. 생성만 있을
 * 때는 드러나지 않았지만, 변경·취소가 더해지면 취소 제안에 "추가하기"가 붙는다 — 조치와 확인 사유는
 * 서로를 대신할 수 없는 두 축이다.
 *
 * <p>{@code domain:user}의 {@code ScheduleActionType}과 값이 같다. 자동화 설정은 조치별로 판정하므로
 * ({@code SEMI_AUTOMATIC}은 생성만 자동) 두 열거형이 어긋나면 그 판정이 통째로 어긋난다.
 */
public enum ProposalType {
    CREATE,
    UPDATE,
    CANCEL
}
