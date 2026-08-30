package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * AI 제안이 요청하는 조치.
 *
 * <p>지금 실제로 나오는 값은 {@code CREATE}와 {@code NEEDS_REVIEW} 둘뿐이다. 해석기는 기존 일정을
 * 찾아 고치거나 취소하는 개념이 없어서 {@code UPDATE}/{@code CANCEL}을 만들어내지 못한다. 클라이언트
 * 모델과 값을 맞추기 위해 열거만 해 두고, 감지하지 않는 조치를 지어내지 않는다.
 */
public enum ProposalType {
    CREATE,
    UPDATE,
    CANCEL,
    NEEDS_REVIEW
}
