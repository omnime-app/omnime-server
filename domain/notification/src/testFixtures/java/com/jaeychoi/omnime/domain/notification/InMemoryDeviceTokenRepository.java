package com.jaeychoi.omnime.domain.notification;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 유일성의 축을 실제 저장소와 같게 흉내 낸다 — 키는 사용자가 아니라 {@code (provider, token)}이다.
 * 이 축이 어긋나면 "같은 기기 재등록"과 "기기 주인이 바뀌는" 두 규칙이 테스트에서 증명되지 않는다.
 */
public class InMemoryDeviceTokenRepository implements DeviceTokenRepository {

    private final Map<String, DeviceToken> rows = new LinkedHashMap<>();

    @Override
    public DeviceToken register(DeviceToken deviceToken) {
        DeviceToken existing = rows.get(key(deviceToken.provider(), deviceToken.token()));
        DeviceToken stored = existing == null
                ? deviceToken
                : new DeviceToken(
                        existing.id(),
                        deviceToken.userId(),
                        deviceToken.token(),
                        deviceToken.platform(),
                        deviceToken.provider(),
                        deviceToken.environment(),
                        existing.registeredAt(),
                        deviceToken.lastSeenAt());
        rows.put(key(stored.provider(), stored.token()), stored);
        return stored;
    }

    @Override
    public List<DeviceToken> findAllByUserIdAndProvider(UUID userId, PushProvider provider) {
        return rows.values().stream()
                .filter(row -> row.userId().equals(userId) && row.provider() == provider)
                .toList();
    }

    @Override
    public void deleteByUserIdAndProviderAndToken(UUID userId, PushProvider provider, String token) {
        rows.entrySet()
                .removeIf(entry -> entry.getKey().equals(key(provider, token))
                        && entry.getValue().userId().equals(userId));
    }

    @Override
    public void deleteByProviderAndToken(PushProvider provider, String token) {
        rows.remove(key(provider, token));
    }

    @Override
    public void deleteAllByUserId(UUID userId) {
        rows.entrySet().removeIf(entry -> entry.getValue().userId().equals(userId));
    }

    /** 등록된 기기 토큰 전부. 유일성의 축이 실제로 지켜졌는지를 보는 테스트가 쓴다. */
    public List<DeviceToken> all() {
        return List.copyOf(rows.values());
    }

    private static String key(PushProvider provider, String token) {
        return provider + ":" + token;
    }
}
