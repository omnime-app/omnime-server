package com.jaeychoi.omnime.domain.user.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;

import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.auth.usecase.SocialSignInTest;

class UpdateAutomationSettingsTest {

    private final SocialSignInTest.InMemoryUsers users = new SocialSignInTest.InMemoryUsers();
    private final InMemoryAutomationSettings settings = new InMemoryAutomationSettings();
    private final UpdateAutomationSettings updateAutomationSettings = new UpdateAutomationSettings(users, settings);

    @Test
    void startsFromDefaultsWhenNoRowExistsYet() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        AutomationSettings updated = updateAutomationSettings.update(
                user.id(), new AutomationSettingsUpdate(AutomationMode.AUTOMATIC, null, null));

        assertThat(updated.defaultMode()).isEqualTo(AutomationMode.AUTOMATIC);
        assertThat(updated.minimumConfidence()).as("주지 않은 필드는 기본값을 그대로 따른다").isEqualTo(0.85);
        assertThat(updated.sourceOverrides())
                .as("주지 않은 필드는 기본값을 그대로 따른다")
                .containsEntry(InputSourceKey.direct(DirectInputKind.IMAGE), AutomationMode.MANUAL)
                .containsEntry(InputSourceKey.direct(DirectInputKind.TEXT), AutomationMode.MANUAL);
    }

    @Test
    void changesOnlyTheFieldsGivenInTheRequest() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new AutomationSettings(
                user.id(),
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(InputSourceKey.of("slack"), AutomationMode.AUTOMATIC),
                0.7));

        AutomationSettings updated =
                updateAutomationSettings.update(user.id(), new AutomationSettingsUpdate(null, null, 0.9));

        assertThat(updated.defaultMode()).as("주지 않은 필드는 그대로다").isEqualTo(AutomationMode.SEMI_AUTOMATIC);
        assertThat(updated.minimumConfidence()).isEqualTo(0.9);
        assertThat(updated.sourceOverrides())
                .as("주지 않은 필드는 그대로다")
                .containsEntry(InputSourceKey.of("slack"), AutomationMode.AUTOMATIC);
    }

    @Test
    void updatesOnlyTheGivenSourceOverrideKeys() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new AutomationSettings(
                user.id(),
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(
                        InputSourceKey.of("slack"),
                        AutomationMode.AUTOMATIC,
                        InputSourceKey.of("discord"),
                        AutomationMode.MANUAL),
                0.85));

        AutomationSettings updated = updateAutomationSettings.update(
                user.id(),
                new AutomationSettingsUpdate(null, Map.of(InputSourceKey.of("webex"), AutomationMode.MANUAL), null));

        assertThat(updated.sourceOverrides())
                .containsEntry(InputSourceKey.of("slack"), AutomationMode.AUTOMATIC)
                .containsEntry(InputSourceKey.of("discord"), AutomationMode.MANUAL)
                .containsEntry(InputSourceKey.of("webex"), AutomationMode.MANUAL);
    }

    @Test
    void removesTheOverrideWhenItsValueIsNull() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new AutomationSettings(
                user.id(),
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(InputSourceKey.direct(DirectInputKind.IMAGE), AutomationMode.MANUAL),
                0.85));

        Map<InputSourceKey, AutomationMode> removeImageOverride = new HashMap<>();
        removeImageOverride.put(InputSourceKey.direct(DirectInputKind.IMAGE), null);

        AutomationSettings updated = updateAutomationSettings.update(
                user.id(), new AutomationSettingsUpdate(null, removeImageOverride, null));

        assertThat(updated.sourceOverrides())
                .as("null 값의 재정의는 제거돼 기본 모드를 따른다")
                .doesNotContainKey(InputSourceKey.direct(DirectInputKind.IMAGE));
        assertThat(updated.modeFor(InputSourceKey.direct(DirectInputKind.IMAGE)))
                .isEqualTo(AutomationMode.SEMI_AUTOMATIC);
    }

    @Test
    void aKeyThatDiffersOnlyInCaseUpdatesTheSameOverride() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        settings.save(new AutomationSettings(
                user.id(),
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(InputSourceKey.of("slack"), AutomationMode.MANUAL),
                0.85));

        AutomationSettings updated = updateAutomationSettings.update(
                user.id(),
                new AutomationSettingsUpdate(null, Map.of(InputSourceKey.of("SLACK"), AutomationMode.AUTOMATIC), null));

        assertThat(updated.sourceOverrides())
                .as("대문자로 온 키가 같은 출처의 재정의를 덮어쓴다 — 두 행으로 갈라지지 않는다")
                .containsExactly(entry(InputSourceKey.of("slack"), AutomationMode.AUTOMATIC));
    }

    @Test
    void storesAnOverrideForASourceTheDomainHasNeverHeardOf() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        AutomationSettings updated = updateAutomationSettings.update(
                user.id(),
                new AutomationSettingsUpdate(null, Map.of(InputSourceKey.of("gmail"), AutomationMode.AUTOMATIC), null));

        assertThat(updated.modeFor(InputSourceKey.of("gmail")))
                .as("제공자가 늘어도 이 모듈은 바뀌지 않는다")
                .isEqualTo(AutomationMode.AUTOMATIC);
    }

    @Test
    void failsWhenMinimumConfidenceIsAboveOne() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        assertThatThrownBy(
                        () -> updateAutomationSettings.update(user.id(), new AutomationSettingsUpdate(null, null, 1.1)))
                .isInstanceOf(InvalidMinimumConfidenceException.class);
    }

    @Test
    void failsWhenMinimumConfidenceIsBelowZero() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        assertThatThrownBy(() ->
                        updateAutomationSettings.update(user.id(), new AutomationSettingsUpdate(null, null, -0.1)))
                .isInstanceOf(InvalidMinimumConfidenceException.class);
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> updateAutomationSettings.update(
                        gone, new AutomationSettingsUpdate(AutomationMode.MANUAL, null, null)))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
    }
}
