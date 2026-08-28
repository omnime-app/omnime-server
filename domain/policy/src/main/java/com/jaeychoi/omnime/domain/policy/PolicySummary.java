package com.jaeychoi.omnime.domain.policy;

import java.time.Instant;
import java.util.UUID;

/** 버전 목록 조회용 요약. 본문 {@code content}는 포함하지 않는다. */
public record PolicySummary(UUID id, PolicyType type, String version, Instant effectiveAt, Instant createdAt) {

    static PolicySummary from(Policy policy) {
        return new PolicySummary(
                policy.id(), policy.type(), policy.version(), policy.effectiveAt(), policy.createdAt());
    }
}
