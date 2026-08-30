package com.jaeychoi.omnime.domain.notification;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 기기가 받은 푸시 토큰을 등록한다. 같은 기기가 다시 등록해도 행은 하나다 — 판정은 저장소의
 * {@code (provider, token)} 유니크 제약이 한다.
 */
@RequiredArgsConstructor
public class RegisterDeviceToken {

    private final DeviceTokenRepository deviceTokens;
    private final PushEnvironment defaultEnvironment;
    private final Clock clock;

    public DeviceToken register(UUID userId, DeviceTokenRegistration registration) {
        DeviceTokenRegistration resolved = registration.withEnvironmentOrDefault(defaultEnvironment);
        return deviceTokens.register(DeviceToken.register(userId, resolved, clock.instant()));
    }
}
