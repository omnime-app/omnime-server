package com.jaeychoi.omnime.domain.support.intake;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/** 막 접수된 신고 한 줄. 같은 대상의 신고는 건 하나로 모인다. */
public record NewReport(String targetType, UUID targetId, UUID reporterId, Instant receivedAt) {
    public NewReport {
        Objects.requireNonNull(targetType, "targetType");
        Objects.requireNonNull(targetId, "targetId");
        Objects.requireNonNull(reporterId, "reporterId");
        Objects.requireNonNull(receivedAt, "receivedAt");
    }
}
