package com.jaeychoi.omnime.domain.notification;

import java.util.UUID;

import lombok.RequiredArgsConstructor;

/**
 * 로그아웃하는 기기가 자기 토큰을 놓는다.
 *
 * <p>정리 차원의 기능이 아니다. 놓지 않으면 그 기기에 다음으로 로그인한 사람이 앞사람 앞으로 온 푸시를
 * 받는다. 기기 캘린더를 여러 계정이 거쳐 가는 것과 같은 상황이고, 여기서는 알림 내용이 그대로 새는
 * 만큼 더 나쁘다.
 *
 * <p>없는 토큰을 놓는 것은 오류가 아니다. 로그아웃은 다시 시도할 수 없는 지점이라 여기서 실패를
 * 만들면 앱이 할 수 있는 일이 없다.
 */
@RequiredArgsConstructor
public class UnregisterDeviceToken {

    private final DeviceTokenRepository deviceTokens;

    public void unregister(UUID userId, PushProvider provider, String token) {
        if (token == null || token.isBlank()) {
            throw new InvalidDeviceTokenException("token is blank");
        }
        deviceTokens.deleteByUserIdAndProviderAndToken(userId, provider, token.strip());
    }
}
