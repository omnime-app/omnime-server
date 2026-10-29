package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationSource;

/**
 * 이 해석 결과를 사용자 확인 없이 확정해도 되는지 판정한다.
 *
 * <p>판정 근거인 자동화 설정은 {@code domain:user}에 있고 {@code domain:interpretation}은 그 모듈을
 * 알지 못한다. 엮는 일은 {@code app:api}가 한다.
 *
 * <p>{@code type}을 함께 받는 이유는 자동화 설정이 <b>조치별로</b> 판정하기 때문이다 — 변경은 생성보다, 취소는
 * 변경보다 높은 신뢰도 하한을 넘어야 자동으로 넘어가고, 메신저의 취소는 언제나 묻는다. 이 인자가 없으면
 * 그 규칙이 동작할 수 없다.
 */
public interface ProposalReviewPolicy {

    /**
     * {@code connectionId}는 <b>어느 연동에서 왔는지</b>다. 있으면 언제나 확인이다 — 연동은 모임에 붙고, 모임
     * 연동에서 찾은 일정은 멤버가 확인해 만든다(2026-10-05 사용자 결정).
     *
     * <p>{@code null}이면 연동에서 온 입력이 아니다. 그때는 입력 출처 단위 설정을 쓴다.
     */
    ProposalReview review(
            UUID userId, InterpretationSource source, ProposalType type, double confidence, UUID connectionId);
}
