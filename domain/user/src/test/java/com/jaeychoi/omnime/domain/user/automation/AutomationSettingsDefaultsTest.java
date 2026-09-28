package com.jaeychoi.omnime.domain.user.automation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * <b>고른 모드가 이름대로 동작하는가.</b>
 *
 * <p>앞서 기본값이 직접 입력(text/image)을 MANUAL로 고정해 두었다. 그래서 사용자가 완전자동을 골라도
 * 자기가 넣은 사진과 글은 계속 확인을 받았고, 그 예외는 화면 어디에도 적혀 있지 않았다. 여기서 못
 * 박는 것은 <b>기본값이 어떤 출처도 미리 고정하지 않는다</b>는 것이다.
 */
class AutomationSettingsDefaultsTest {

    private static final UUID USER = UUID.randomUUID();

    @Test
    @DisplayName("기본값은 출처별 재정의를 하나도 두지 않는다")
    void startsWithNoSourceOverridesAtAll() {
        assertThat(AutomationSettings.defaults(USER).sourceOverrides())
                .as("재정의는 사용자가 연동한 곳마다 스스로 만드는 것이지 미리 깔아 두는 것이 아니다")
                .isEmpty();
    }

    @Test
    @DisplayName("완전자동을 고르면 직접 넣은 것도 확인 없이 반영된다")
    void fullyAutomaticMeansFullyAutomaticEvenForWhatTheUserSentThemselves() {
        AutomationSettings automatic = new AutomationSettings(
                USER,
                AutomationMode.AUTOMATIC,
                AutomationSettings.defaults(USER).sourceOverrides(),
                0.85);

        for (DirectInputKind kind : DirectInputKind.values()) {
            assertThat(automatic.modeFor(InputSourceKey.direct(kind)))
                    .as("%s", kind)
                    .isEqualTo(AutomationMode.AUTOMATIC);
        }
        for (AppOriginKind kind : AppOriginKind.values()) {
            assertThat(automatic.modeFor(InputSourceKey.appOrigin(kind)))
                    .as("%s", kind)
                    .isEqualTo(AutomationMode.AUTOMATIC);
        }
    }

    /**
     * 고정을 푼 자리를 받치는 것이 이 관문이다. 모드가 무엇이든 신뢰도가 문턱에 못 미치면 확인을
     * 받으므로, 오인식이 조용히 달력에 들어가는 길은 여전히 막혀 있다.
     */
    @Test
    @DisplayName("완전자동이어도 신뢰도가 문턱에 못 미치면 확인을 받는다")
    void lowConfidenceStillAsksEvenInTheFullyAutomaticMode() {
        AutomationSettings automatic = new AutomationSettings(USER, AutomationMode.AUTOMATIC, java.util.Map.of(), 0.85);

        assertThat(AutomationPolicy.requiresConfirmation(
                        automatic, ScheduleActionType.CREATE, 0.5, InputSourceKey.direct(DirectInputKind.IMAGE)))
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(
                        automatic, ScheduleActionType.CREATE, 0.9, InputSourceKey.direct(DirectInputKind.IMAGE)))
                .isFalse();
    }

    /**
     * 기본은 자동이다. 확인이 기본이면 연동을 붙여도 달력에는 아무것도 들어오지 않고 받은함에 제안만
     * 쌓인다. 조용히 틀리는 길은 신뢰도 하한과 취소 확인이 막는다.
     */
    @Test
    @DisplayName("기본 모드는 자동이다")
    void everythingIsAutomaticUntilTheUserSaysOtherwise() {
        AutomationSettings defaults = AutomationSettings.defaults(USER);

        assertThat(defaults.defaultMode()).isEqualTo(AutomationMode.AUTOMATIC);
        assertThat(defaults.modeFor(InputSourceKey.of("slack"))).isEqualTo(AutomationMode.AUTOMATIC);
        assertThat(defaults.modeFor(InputSourceKey.direct(DirectInputKind.IMAGE)))
                .isEqualTo(AutomationMode.AUTOMATIC);
    }

    /** 기본값이 자동이어도 취소는 확인을 받는다. 확신이 1.0이어도 같다. */
    @Test
    @DisplayName("기본값에서도 취소는 묻는다")
    void defaultsStillAskBeforeCancelling() {
        AutomationSettings defaults = AutomationSettings.defaults(USER);

        assertThat(AutomationPolicy.requiresConfirmation(
                        defaults, ScheduleActionType.CANCEL, 1.0, InputSourceKey.of("slack")))
                .isTrue();
        assertThat(AutomationPolicy.requiresConfirmation(
                        defaults, ScheduleActionType.CREATE, 0.9, InputSourceKey.of("slack")))
                .isFalse();
    }

    /**
     * 음성도 <b>재정의로 따로 깔지 않고</b> 기본 모드를 받는다 — 깔아 두면 사용자가 고른 모드와 달리
     * 음성만 다르게 도는, 앞서 걷어낸 예외가 되살아난다.
     */
    @Test
    @DisplayName("음성은 재정의 없이 기본 모드를 따른다")
    void voiceFollowsTheDefaultModeWithoutAPinnedOverride() {
        AutomationSettings defaults = AutomationSettings.defaults(USER);
        InputSourceKey voice = InputSourceKey.appOrigin(AppOriginKind.VOICE);

        assertThat(voice.value()).isEqualTo("voice");
        assertThat(defaults.modeFor(voice)).isEqualTo(defaults.defaultMode());
        assertThat(defaults.sourceOverrides()).doesNotContainKey(voice);
    }

    @Test
    @DisplayName("음성에만 다른 모드를 걸 수 있다")
    void voiceCanBeConfiguredApartFromTypedText() {
        AutomationSettings settings = AutomationSettings.defaults(USER)
                .applying(new AutomationSettingsUpdate(
                        null, Map.of(InputSourceKey.appOrigin(AppOriginKind.VOICE), AutomationMode.MANUAL), null));

        assertThat(settings.modeFor(InputSourceKey.of("VOICE"))).isEqualTo(AutomationMode.MANUAL);
        assertThat(settings.modeFor(InputSourceKey.direct(DirectInputKind.TEXT)))
                .as("말로 한 것과 친 것은 같은 텍스트지만 설정은 따로 간다")
                .isEqualTo(AutomationMode.AUTOMATIC);
    }
}
