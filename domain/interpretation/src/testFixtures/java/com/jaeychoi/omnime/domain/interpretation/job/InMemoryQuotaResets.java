package com.jaeychoi.omnime.domain.interpretation.job;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** 테스트 전용. 가장 최근 초기화만 기억한다 — 구간이 보는 것이 그것뿐이다. */
public final class InMemoryQuotaResets implements QuotaResetRepository {

    private final Map<UUID, Instant> latest = new HashMap<>();

    @Override
    public Optional<Instant> latestResetAt(UUID userId) {
        return Optional.ofNullable(latest.get(userId));
    }

    @Override
    public boolean record(UUID userId, UUID adminId, Instant resetAt) {
        latest.merge(userId, resetAt, (kept, incoming) -> kept.isAfter(incoming) ? kept : incoming);
        return true;
    }
}
