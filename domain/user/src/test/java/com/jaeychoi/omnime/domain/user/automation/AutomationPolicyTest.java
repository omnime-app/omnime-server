package com.jaeychoi.omnime.domain.user.automation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class AutomationPolicyTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Test
    void alwaysRequiresConfirmationWhenConfidenceIsBelowTheThreshold_evenInAutomaticMode() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.AUTOMATIC, Map.of(), 0.85);

        boolean result = AutomationPolicy.requiresConfirmation(
                settings, ScheduleActionType.CREATE, 0.84, InputSourceKey.of("slack"));

        assertThat(result).isTrue();
    }

    @Test
    void automaticModeNeverRequiresConfirmationOnceConfidenceMeetsTheThreshold() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.AUTOMATIC, Map.of(), 0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKey.of("slack")))
                .isFalse();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.UPDATE, 0.99, InputSourceKey.of("slack")))
                .isFalse();
    }

    /**
     * 취소는 "모두 자동"에서도, 확신이 1.0이어도 묻는다. 잘못 지운 일정은 알아채기 어렵고, 되돌리기는
     * 알아챈 사람만 쓸 수 있다. 연동별로 자동을 골라 두어도 같다.
     */
    @Test
    void neverAppliesACancellationAutomatically_evenInAutomaticModeAtFullConfidence() {
        UUID connectionId = UUID.randomUUID();
        AutomationSettings settings = new AutomationSettings(
                USER_ID,
                AutomationMode.AUTOMATIC,
                Map.of(InputSourceKey.of("slack"), AutomationMode.AUTOMATIC),
                Map.of(connectionId, AutomationMode.AUTOMATIC),
                0.5);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CANCEL, 1.0, InputSourceKey.of("slack")))
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CANCEL, 1.0, InputSourceKey.of("slack"), connectionId))
                .isTrue();
        assertThat(ScheduleActionType.CANCEL.appliesAutomatically()).isFalse();
        assertThat(ScheduleActionType.UPDATE.appliesAutomatically()).isTrue();
    }

    /**
     * 조치별 하한은 <b>자동 모드에서도</b> 걸린다. 자동으로 두었다는 것이 "무엇이든 지워도 좋다"는
     * 뜻은 아니다.
     */
    @Test
    void holdsUpdatesAndCancellationsToAHigherBarThanTheUserSet() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.AUTOMATIC, Map.of(), 0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.86, InputSourceKey.of("slack")))
                .as("생성은 사용자가 정한 값 그대로")
                .isFalse();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.UPDATE, 0.86, InputSourceKey.of("slack")))
                .as("변경은 0.90을 넘어야 한다")
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CANCEL, 0.92, InputSourceKey.of("slack")))
                .as("취소는 0.95를 넘어야 한다 — 지워진 일정은 틀렸다는 것도 보이지 않는다")
                .isTrue();
    }

    /** 하한은 바닥을 받치는 것이지 천장이 아니다. 사용자가 더 엄격하면 그쪽을 따른다. */
    @Test
    void keepsTheUserSettingWhenItIsStricterThanTheActionFloor() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.AUTOMATIC, Map.of(), 0.98);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.UPDATE, 0.95, InputSourceKey.of("slack")))
                .isTrue();
    }

    @Test
    void manualModeAlwaysRequiresConfirmationRegardlessOfConfidence() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.MANUAL, Map.of(), 0.5);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 1.0, InputSourceKey.of("slack")))
                .isTrue();
    }

    @Test
    void semiAutomaticModeAutomatesOnlyCreation() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.SEMI_AUTOMATIC, Map.of(), 0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKey.of("slack")))
                .as("생성은 자동")
                .isFalse();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.UPDATE, 0.9, InputSourceKey.of("slack")))
                .as("수정은 확인")
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CANCEL, 0.9, InputSourceKey.of("slack")))
                .as("취소는 확인")
                .isTrue();
    }

    @Test
    void usesTheSourceOverrideInsteadOfTheDefaultModeWhenPresent() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID,
                AutomationMode.AUTOMATIC,
                Map.of(InputSourceKey.direct(DirectInputKind.TEXT), AutomationMode.MANUAL),
                0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKey.direct(DirectInputKind.TEXT)))
                .as("TEXT는 재정의로 MANUAL이라 확인이 필요하다")
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKey.of("slack")))
                .as("재정의가 없는 SLACK은 기본 모드(AUTOMATIC)를 따른다")
                .isFalse();
    }

    @Test
    void matchesTheOverrideRegardlessOfHowTheKeyWasSpelled() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID, AutomationMode.AUTOMATIC, Map.of(InputSourceKey.of("SLACK"), AutomationMode.MANUAL), 0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKey.of(" slack ")))
                .as("대소문자와 공백이 달라도 같은 출처의 재정의다")
                .isTrue();
    }

    @Test
    void anUnknownSourceFollowsTheDefaultMode() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID,
                AutomationMode.MANUAL,
                Map.of(InputSourceKey.direct(DirectInputKind.TEXT), AutomationMode.AUTOMATIC),
                0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKey.of("gmail")))
                .as("이 모듈이 모르는 출처도 판정을 멈추지 않고 기본 모드를 따른다")
                .isTrue();
    }
}
