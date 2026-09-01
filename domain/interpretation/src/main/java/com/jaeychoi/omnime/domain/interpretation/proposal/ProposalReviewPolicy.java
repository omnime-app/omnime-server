package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;

/**
 * 이 해석 결과를 사용자 확인 없이 확정해도 되는지 판정한다.
 *
 * <p>판정 근거인 자동화 설정은 {@code domain:user}에 있고 {@code domain:interpretation}은 그 모듈을
 * 알지 못한다. 엮는 일은 {@code app:api}가 한다.
 *
 * <p>{@code type}을 함께 받는 이유는 자동화 설정이 <b>조치별로</b> 판정하기 때문이다 — 반자동 모드는
 * 생성만 자동으로 넘기고 변경·취소는 확인을 받는다. 이 인자가 없으면 그 규칙이 동작할 수 없다.
 */
public interface ProposalReviewPolicy {

    ProposalReview review(UUID userId, InterpretationSource source, ProposalType type, double confidence);
}
