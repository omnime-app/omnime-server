package com.jaeychoi.omnime.domain.admin.queue;

import java.time.Instant;
import java.util.List;

/**
 * 해석 잡이 빈손으로 끝난 것 — 사유별 수(지난 24시간)와 최근 것 몇 줄.
 *
 * @param since 이때부터 끝난 잡만 센다
 * @param reasons 상태·사유별 수, 많은 차례
 * @param recent 최근에 끝난 차례로 {@code limit}줄까지
 * @param more 최근 목록 밖에 줄이 더 있다
 */
public record InterpretationFailures(
        Instant readAt,
        Instant since,
        List<FailureReasonCount> reasons,
        int limit,
        boolean more,
        List<FailedInterpretationJob> recent) {

    public InterpretationFailures {
        reasons = List.copyOf(reasons);
        recent = List.copyOf(recent);
    }
}
