package com.jaeychoi.omnime.domain.user;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class AutomationPolicyTest {

    private static final UUID USER_ID = UUID.randomUUID();

    @Test
    void alwaysRequiresConfirmationWhenConfidenceIsBelowTheThreshold_evenInAutomaticMode() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.AUTOMATIC, Map.of(), 0.85);

        boolean result =
                AutomationPolicy.requiresConfirmation(settings, ScheduleActionType.CREATE, 0.84, InputSourceKind.SLACK);

        assertThat(result).isTrue();
    }

    @Test
    void automaticModeNeverRequiresConfirmationOnceConfidenceMeetsTheThreshold() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.AUTOMATIC, Map.of(), 0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKind.SLACK))
                .isFalse();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.UPDATE, 0.9, InputSourceKind.SLACK))
                .isFalse();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CANCEL, 0.9, InputSourceKind.SLACK))
                .isFalse();
    }

    @Test
    void manualModeAlwaysRequiresConfirmationRegardlessOfConfidence() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.MANUAL, Map.of(), 0.5);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 1.0, InputSourceKind.SLACK))
                .isTrue();
    }

    @Test
    void semiAutomaticModeAutomatesOnlyCreation() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.SEMI_AUTOMATIC, Map.of(), 0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKind.SLACK))
                .as("생성은 자동")
                .isFalse();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.UPDATE, 0.9, InputSourceKind.SLACK))
                .as("수정은 확인")
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CANCEL, 0.9, InputSourceKind.SLACK))
                .as("취소는 확인")
                .isTrue();
    }

    @Test
    void usesTheSourceOverrideInsteadOfTheDefaultModeWhenPresent() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID, AutomationMode.AUTOMATIC, Map.of(InputSourceKind.TEXT, AutomationMode.MANUAL), 0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKind.TEXT))
                .as("TEXT는 재정의로 MANUAL이라 확인이 필요하다")
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(
                        settings, ScheduleActionType.CREATE, 0.9, InputSourceKind.SLACK))
                .as("재정의가 없는 SLACK은 기본 모드(AUTOMATIC)를 따른다")
                .isFalse();
    }
}
