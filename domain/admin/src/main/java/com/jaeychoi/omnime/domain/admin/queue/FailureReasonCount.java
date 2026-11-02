package com.jaeychoi.omnime.domain.admin.queue;

/**
 * 실패 사유 하나의 수.
 *
 * @param status {@code NO_SCHEDULE}·{@code FAILED}
 * @param failureReason 사유. 사유를 적기 전의 옛 잡은 비어 있다
 */
public record FailureReasonCount(String status, String failureReason, long count) {}
