package com.jaeychoi.omnime.app.api.config;

import java.util.UUID;

import com.jaeychoi.omnime.domain.notification.DeviceTokenRepository;
import com.jaeychoi.omnime.domain.user.account.WithdrawalTeardown;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴하면 그 계정의 푸시 수신 주소를 전부 놓는다. {@code domain:user}는
 * {@code domain:notification}을 알지 못하므로 엮는 일은 {@code app:api}가 한다.
 *
 * <p>기기 토큰은 기록이 아니라 <b>배달 주소</b>다. 남겨 두면 탈퇴한 사람의 잠금 화면에 알림이 뜬다.
 * 그 기기를 다음 사람이 쓰고 있으면 남의 알림 내용까지 그대로 새는데, 그것은
 * {@code UnregisterDeviceToken}이 로그아웃에서 이미 막기로 한 상황과 같은 것이다 —— 탈퇴는 그보다
 * 강한 종료인데 그동안 아무것도 놓지 않았다.
 */
@RequiredArgsConstructor
final class DeviceTokenWithdrawalTeardown implements WithdrawalTeardown {

    private final DeviceTokenRepository deviceTokens;

    @Override
    public void tearDown(UUID userId) {
        deviceTokens.deleteAllByUserId(userId);
    }
}
