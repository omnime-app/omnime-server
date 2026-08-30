package com.jaeychoi.omnime.domain.interpretation.proposal;

/**
 * 자동화 설정에 비춘 제안 한 건의 판정.
 *
 * <p>{@code belowMinimumConfidence}면 확인이 필요할 뿐 아니라 제안 자체가
 * {@link ProposalType#NEEDS_REVIEW}가 된다.
 */
public record ProposalReview(boolean belowMinimumConfidence, boolean requiresConfirmation) {}
