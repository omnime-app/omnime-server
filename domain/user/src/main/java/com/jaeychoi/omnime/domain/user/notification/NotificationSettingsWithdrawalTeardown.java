package com.jaeychoi.omnime.domain.user.notification;

import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.WithdrawalTeardown;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴하면 알림 수신 설정의 스위치를 전부 내린다.
 *
 * <p><b>이 관심사만 행을 지우지 않는다.</b> {@code marketing_agreed_at}이 남아야 하기 때문이고, 그
 * 이유는 {@link NotificationSettings#silencing()}에 적어 뒀다.
 *
 * <p>행이 없으면 아무 일도 하지 않는다. 내릴 스위치도, 지킬 동의 시각도 없는 상태라 여기서 행을
 * 만들면 탈퇴가 없던 설정을 새로 만드는 꼴이 된다. 설정 행이 없을 때 발송 경로가 "받는다"로 보는
 * 것은 사실이지만, 그 자리를 막는 것은 이 정리가 아니라 사용자 생존 확인이다.
 */
@RequiredArgsConstructor
public class NotificationSettingsWithdrawalTeardown implements WithdrawalTeardown {

    private final NotificationSettingsRepository settings;

    @Override
    public void tearDown(UUID userId) {
        settings.findByUserId(userId).map(NotificationSettings::silencing).ifPresent(settings::apply);
    }
}
