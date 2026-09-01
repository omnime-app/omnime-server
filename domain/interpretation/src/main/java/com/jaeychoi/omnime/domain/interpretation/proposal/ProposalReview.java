package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * 자동화 설정에 비춘 제안 한 건의 판정.
 *
 * <p>{@code reason}이 비어 있으면 확인 없이 반영한다. 확인 여부를 따로 들지 않는 이유는
 * {@link ProposalReviewReason}에 적어 뒀다 — 두 값을 함께 들면 어긋날 수 있다.
 */
public record ProposalReview(ProposalReviewReason reason) {

    /** 물을 이유가 없다. 자동 반영 대상이다. */
    public static ProposalReview automatic() {
        return new ProposalReview(null);
    }

    public static ProposalReview requiring(ProposalReviewReason reason) {
        return new ProposalReview(reason);
    }

    public boolean requiresConfirmation() {
        return reason != null;
    }
}
