package com.jaeychoi.omnime.domain.user.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 자동화 설정은 기록이 아니라 <b>앞으로의 판정 규칙</b>이다. 남겨 두면 탈퇴 뒤에 도착한 잡 하나가
 * 그 규칙대로 처리된다.
 */
class AutomationSettingsWithdrawalTeardownTest {

    private final InMemoryAutomationSettings automationSettings = new InMemoryAutomationSettings();
    private final AutomationSettingsWithdrawalTeardown teardown =
            new AutomationSettingsWithdrawalTeardown(automationSettings);

    @Test
    void dropsTheRulesTheAccountLeftBehind() {
        UUID userId = UUID.randomUUID();
        automationSettings.save(new AutomationSettings(
                userId, AutomationMode.AUTOMATIC, Map.of(InputSourceKey.of("slack"), AutomationMode.AUTOMATIC), 0.8));

        teardown.tearDown(userId);

        assertThat(automationSettings.findByUserId(userId)).isEmpty();
    }

    @Test
    void acceptsAUserWhoNeverChangedTheDefaults() {
        assertThatCode(() -> teardown.tearDown(UUID.randomUUID())).doesNotThrowAnyException();
    }
}
