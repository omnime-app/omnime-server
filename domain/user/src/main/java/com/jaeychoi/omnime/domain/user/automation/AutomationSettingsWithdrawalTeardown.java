package com.jaeychoi.omnime.domain.user.automation;

import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.WithdrawalTeardown;

import lombok.RequiredArgsConstructor;

/**
 * 탈퇴하면 자동화 설정과 출처별 재정의를 지운다.
 *
 * <p>기록이 아니라 <b>판정 규칙</b>이다. 여기 남은 {@code AUTO}와 임계값은 해석 결과를 확인 없이
 * 일정으로 확정할지를 정하는 값이라, 남겨 두면 탈퇴 뒤에 도착한 잡 하나가 그 규칙대로 처리된다.
 * 지금 무엇을 했는지가 아니라 앞으로 무엇을 할지를 적은 값이므로 남길 이유가 없다.
 */
@RequiredArgsConstructor
public class AutomationSettingsWithdrawalTeardown implements WithdrawalTeardown {

    private final AutomationSettingsRepository automationSettings;

    @Override
    public void tearDown(UUID userId) {
        automationSettings.deleteByUserId(userId);
    }
}
