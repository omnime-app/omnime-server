package com.jaeychoi.omnime.domain.team.invite;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 시험용 틀린 코드 세기. 기간은 없다 — 시험이 {@link #reset}으로 기간이 지난 것을 흉내 낸다. */
public final class InMemoryInviteCodeAttempts implements InviteCodeAttempts {

    private final int limit;
    private final Map<UUID, Integer> failures = new ConcurrentHashMap<>();

    public InMemoryInviteCodeAttempts(int limit) {
        this.limit = limit;
    }

    @Override
    public boolean exhausted(UUID userId) {
        return failuresOf(userId) >= limit;
    }

    @Override
    public void recordFailure(UUID userId) {
        failures.merge(userId, 1, Integer::sum);
    }

    public int failuresOf(UUID userId) {
        return failures.getOrDefault(userId, 0);
    }

    public void reset() {
        failures.clear();
    }
}
