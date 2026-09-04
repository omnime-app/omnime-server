package com.jaeychoi.omnime.domain.notification;

import java.time.Clock;
import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 기기가 받은 푸시 토큰을 등록한다. 같은 기기가 다시 등록해도 행은 하나다 — 판정은 저장소의
 * {@code (provider, token)} 유니크 제약이 한다.
 *
 * <p><b>사용자를 먼저 확인한다.</b> 이 유스케이스만 사용자를 조회하지 않아서, 탈퇴한 계정이 아직
 * 살아 있는 액세스 토큰으로 <b>새 수신 주소를 더할</b> 수 있었다. 나머지 {@code /v1/me/*}는 전부
 * 같은 토큰에 404를 준다.
 */
@RequiredArgsConstructor
public class RegisterDeviceToken {

    private final ActiveUserChecker users;
    private final DeviceTokenRepository deviceTokens;
    private final PushEnvironment defaultEnvironment;
    private final Clock clock;

    public DeviceToken register(UUID userId, DeviceTokenRegistration registration) {
        users.requireActive(userId);
        DeviceTokenRegistration resolved = registration.withEnvironmentOrDefault(defaultEnvironment);
        return deviceTokens.register(DeviceToken.register(userId, resolved, clock.instant()));
    }
}
