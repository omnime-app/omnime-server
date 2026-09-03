package com.jaeychoi.omnime.domain.user.auth.usecase;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.auth.model.RefreshToken;
import com.jaeychoi.omnime.domain.user.auth.model.RefreshTokenRecord;
import com.jaeychoi.omnime.domain.user.auth.port.RefreshTokenStore;

/**
 * 테스트 전용 인메모리 구현. 발급 값은 순번으로 정해져 테스트가 그 값을 그대로 집어 쓸 수 있고,
 * 한 번 쓴 토큰은 다시 쓰이지 않는다는 회전 규칙을 실제 저장소와 같게 지킨다.
 */
public final class InMemoryRefreshTokens implements RefreshTokenStore {

    private final Map<String, RefreshTokenRecord> stored = new HashMap<>();
    private int sequence;

    @Override
    public RefreshToken issue(UUID userId, UUID familyId) {
        String value = "refresh-" + (++sequence);
        stored.put(value, new RefreshTokenRecord(value, userId, familyId, false));
        return new RefreshToken(value, familyId, Instant.parse("2026-01-15T00:00:00Z"));
    }

    @Override
    public Optional<RefreshTokenRecord> find(String value) {
        return Optional.ofNullable(stored.get(value));
    }

    @Override
    public boolean markUsed(String value) {
        RefreshTokenRecord record = stored.get(value);
        if (record == null || record.used()) {
            return false;
        }
        stored.put(value, new RefreshTokenRecord(value, record.userId(), record.familyId(), true));
        return true;
    }

    @Override
    public void revokeFamily(UUID userId, UUID familyId) {
        stored.values()
                .removeIf(record ->
                        record.userId().equals(userId) && record.familyId().equals(familyId));
    }

    @Override
    public void revokeAllForUser(UUID userId) {
        stored.values().removeIf(record -> record.userId().equals(userId));
    }
}
