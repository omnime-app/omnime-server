package com.jaeychoi.omnime.domain.notification;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 한 기기의 푸시 수신 주소.
 *
 * <p>{@code lastSeenAt}은 등록·재등록마다 갱신된다. 앱을 지운 기기의 토큰은 제공자가 알려 주기 전까지
 * 우리 쪽에서는 멀쩡해 보이므로, 오래 다시 오지 않은 행을 지우는 판단 근거가 이 시각 하나다.
 */
public record DeviceToken(
        UUID id,
        UUID userId,
        String token,
        DevicePlatform platform,
        PushProvider provider,
        PushEnvironment environment,
        Instant registeredAt,
        Instant lastSeenAt) {

    static DeviceToken register(UUID userId, DeviceTokenRegistration registration, Instant now) {
        return new DeviceToken(
                UuidV7.generate(),
                userId,
                registration.token(),
                registration.platform(),
                registration.provider(),
                registration.environment(),
                now,
                now);
    }

    /**
     * 토큰 값을 뺀 채로 찍는다. record의 기본 {@code toString}은 모든 필드를 넣으므로, 이 객체를 로그나
     * 예외에 그대로 넘기는 순간 수신 주소가 새어 나간다 — 그것 하나면 그 기기로 푸시를 보낼 수 있다.
     */
    @Override
    public String toString() {
        return "DeviceToken[id=" + id + ", userId=" + userId + ", platform=" + platform + ", provider=" + provider
                + ", environment=" + environment + "]";
    }
}
