package com.jaeychoi.omnime.domain.user.automation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 자동화 반영 방식을 <b>연동한 계정 하나하나</b>에 걸 수 있다.
 *
 * <p>같은 제공자를 여럿 연동하는 것이 실재하기 때문이다 — Slack은 워크스페이스마다, Discord는
 * 서버마다 연동 행이 따로 생긴다. 회사 워크스페이스는 자동으로 넣고 사이드 프로젝트는 확인을 받는
 * 것이 사용자가 실제로 원하는 구분인데, 제공자 키 하나로는 그 둘을 가를 수 없었다.
 */
class AutomationConnectionOverrideTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID WORK = UUID.randomUUID();
    private static final UUID SIDE = UUID.randomUUID();
    private static final InputSourceKey SLACK = InputSourceKey.of("slack");

    @Test
    void aConnectionOverrideBeatsTheProviderOverride() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID,
                AutomationMode.MANUAL,
                Map.of(SLACK, AutomationMode.SEMI_AUTOMATIC),
                Map.of(WORK, AutomationMode.AUTOMATIC),
                0.85);

        assertThat(settings.modeFor(SLACK, WORK)).isEqualTo(AutomationMode.AUTOMATIC);
    }

    /** 재정의를 걸지 않은 연동은 제 제공자의 설정을 물려받는다. 연동마다 다시 정하게 하지 않는다. */
    @Test
    void aConnectionWithoutItsOwnOverrideFollowsTheProvider() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID,
                AutomationMode.MANUAL,
                Map.of(SLACK, AutomationMode.SEMI_AUTOMATIC),
                Map.of(WORK, AutomationMode.AUTOMATIC),
                0.85);

        assertThat(settings.modeFor(SLACK, SIDE)).isEqualTo(AutomationMode.SEMI_AUTOMATIC);
    }

    /** 제공자 재정의도 없으면 기본 모드다. 좁은 것부터 세 칸을 차례로 본다. */
    @Test
    void neitherOverrideFallsBackToTheDefaultMode() {
        AutomationSettings settings = new AutomationSettings(USER_ID, AutomationMode.MANUAL, Map.of(), Map.of(), 0.85);

        assertThat(settings.modeFor(SLACK, SIDE)).isEqualTo(AutomationMode.MANUAL);
    }

    /** 연동에서 온 입력이 아니면 연동 재정의를 보지 않는다. 직접 입력과 공유하기가 그렇다. */
    @Test
    void inputThatCameFromNoConnectionIgnoresConnectionOverrides() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID, AutomationMode.MANUAL, Map.of(), Map.of(WORK, AutomationMode.AUTOMATIC), 0.85);

        assertThat(settings.modeFor(InputSourceKey.of("text"), null)).isEqualTo(AutomationMode.MANUAL);
    }

    /**
     * <b>신뢰도 하한이 연동 설정보다 앞에 있다.</b> 어느 칸에서 자동을 골랐든 조치별 하한 아래로는
     * 자동 반영이 내려가지 않는다.
     */
    @Test
    void aConnectionSetToAutomaticStillObeysTheConfidenceFloor() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID, AutomationMode.MANUAL, Map.of(), Map.of(WORK, AutomationMode.AUTOMATIC), 0.5);

        assertThat(AutomationPolicy.requiresConfirmation(settings, ScheduleActionType.CANCEL, 0.94, SLACK, WORK))
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(settings, ScheduleActionType.CANCEL, 0.95, SLACK, WORK))
                .isFalse();
    }

    /** 값을 비워 보내면 그 연동의 재정의가 사라지고 다시 제공자 설정을 따른다. */
    @Test
    void aNullModeRemovesTheConnectionOverride() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID,
                AutomationMode.MANUAL,
                Map.of(SLACK, AutomationMode.SEMI_AUTOMATIC),
                Map.of(WORK, AutomationMode.AUTOMATIC),
                0.85);

        Map<UUID, AutomationMode> removal = new HashMap<>();
        removal.put(WORK, null);
        AutomationSettings updated = settings.applying(new AutomationSettingsUpdate(null, null, removal, null));

        assertThat(updated.connectionOverrides()).doesNotContainKey(WORK);
        assertThat(updated.modeFor(SLACK, WORK)).isEqualTo(AutomationMode.SEMI_AUTOMATIC);
    }

    /** 준 키만 갱신한다. 손대지 않은 연동의 설정은 그대로 남는다. */
    @Test
    void updatingOneConnectionLeavesTheOthersAlone() {
        AutomationSettings settings = new AutomationSettings(
                USER_ID,
                AutomationMode.MANUAL,
                Map.of(),
                Map.of(WORK, AutomationMode.AUTOMATIC, SIDE, AutomationMode.SEMI_AUTOMATIC),
                0.85);

        AutomationSettings updated =
                settings.applying(new AutomationSettingsUpdate(null, null, Map.of(WORK, AutomationMode.MANUAL), null));

        assertThat(updated.modeFor(SLACK, WORK)).isEqualTo(AutomationMode.MANUAL);
        assertThat(updated.modeFor(SLACK, SIDE)).isEqualTo(AutomationMode.SEMI_AUTOMATIC);
    }
}
