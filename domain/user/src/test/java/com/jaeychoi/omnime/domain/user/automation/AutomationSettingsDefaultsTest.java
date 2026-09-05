package com.jaeychoi.omnime.domain.user.automation;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Arrays;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 기본값이 <b>사용자가 스스로 보낸 입력 전부</b>를 확인 대상으로 두는지.
 *
 * <p>이 시험이 있는 이유는 목록이 한때 손으로 적혀 있었기 때문이다. 공유하기가 새로 생겼을 때 같은
 * 물음을 쓰는 다른 자리(알림 갈래)는 따라갔지만 여기는 그대로였고, 그래서 공유로 들어온 것만 확인
 * 없이 자동 반영됐다. 값을 하나씩 적어 확인하는 대신 enum을 훑는 이유가 그것이다 — 입구가 하나 더
 * 생기면 이 시험이 먼저 깨져야 한다.
 */
class AutomationSettingsDefaultsTest {

    @Test
    @DisplayName("사용자가 스스로 보낸 입력은 모두 확인(MANUAL)으로 시작한다")
    void everyUserSubmittedSourceStartsAsManual() {
        AutomationSettings defaults = AutomationSettings.defaults(UUID.randomUUID());

        Stream<InputSourceKey> userSubmitted = Stream.concat(
                Arrays.stream(DirectInputKind.values()).map(InputSourceKey::direct),
                Arrays.stream(AppOriginKind.values()).map(InputSourceKey::appOrigin));

        userSubmitted.forEach(
                key -> assertThat(defaults.modeFor(key)).as("%s", key.value()).isEqualTo(AutomationMode.MANUAL));
    }

    @Test
    @DisplayName("공유하기도 확인 대상이다")
    void shareIsConfirmedLikeTheOtherThingsTheUserSentThemselves() {
        AutomationSettings defaults = AutomationSettings.defaults(UUID.randomUUID());

        assertThat(defaults.modeFor(InputSourceKey.appOrigin(AppOriginKind.SHARE)))
                .as("공유로 온 글은 사용자가 쓴 것도 아니고 남의 대화 원문이라 오인식 위험이 더 크다")
                .isEqualTo(AutomationMode.MANUAL);
    }

    @Test
    @DisplayName("연동에서 온 것은 기본 모드를 따른다")
    void connectedSourcesStillFollowTheDefaultMode() {
        AutomationSettings defaults = AutomationSettings.defaults(UUID.randomUUID());

        assertThat(defaults.modeFor(InputSourceKey.of("slack")))
                .as("재정의를 두지 않는다. 연동마다 다르게 두는 것은 사용자가 정할 일이다")
                .isEqualTo(AutomationMode.SEMI_AUTOMATIC);
    }
}
