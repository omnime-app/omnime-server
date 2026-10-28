package com.jaeychoi.omnime.domain.support.decide;

import java.util.Objects;
import java.util.UUID;

/**
 * 대상을 신고하고 처리를 기다리는 사람과 그 사람의 첫 신고. 알림에 그 신고를 실어 앱이 문의·신고함의 바로 그 줄을 연다 — 남의 신고 id가 실리지
 * 않게 받는 사람마다 자기 것을 든다.
 */
public record PendingReporter(UUID reporterId, UUID firstReportId) {

    public PendingReporter {
        Objects.requireNonNull(reporterId, "reporterId");
        Objects.requireNonNull(firstReportId, "firstReportId");
    }
}
