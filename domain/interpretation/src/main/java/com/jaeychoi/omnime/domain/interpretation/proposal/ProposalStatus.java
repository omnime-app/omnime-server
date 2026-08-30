package com.jaeychoi.omnime.domain.interpretation.proposal;

/** AI 제안의 처리 상태. 사용자가 확인하기 전까지는 {@code PENDING}이다. */
public enum ProposalStatus {
    PENDING,
    ACCEPTED,
    REJECTED
}
