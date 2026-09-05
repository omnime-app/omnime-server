package com.jaeychoi.omnime.domain.user.automation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.ZoneId;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.account.UserNotFoundException;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;

class GetAutomationSettingsTest {

    private final InMemoryUsers users = new InMemoryUsers();
    private final InMemoryAutomationSettings settings = new InMemoryAutomationSettings();
    private final GetAutomationSettings getAutomationSettings = new GetAutomationSettings(users, settings);

    @Test
    void createsDefaultsOnFirstLookupAndPersistsThem() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);

        AutomationSettings result = getAutomationSettings.settingsFor(user.id());

        assertThat(result.defaultMode()).isEqualTo(AutomationMode.SEMI_AUTOMATIC);
        assertThat(result.minimumConfidence()).isEqualTo(0.85);
        assertThat(result.sourceOverrides())
                .as("사용자가 스스로 보낸 입력은 전부 MANUAL로 시작한다. 음성은 구현된 적이 없어 여기 없다")
                .containsEntry(InputSourceKey.direct(DirectInputKind.IMAGE), AutomationMode.MANUAL)
                .containsEntry(InputSourceKey.direct(DirectInputKind.TEXT), AutomationMode.MANUAL)
                .containsEntry(InputSourceKey.appOrigin(AppOriginKind.SHARE), AutomationMode.MANUAL)
                .hasSize(3);
        assertThat(settings.findByUserId(user.id())).contains(result);
    }

    @Test
    void returnsTheStoredSettingsWhenTheyAlreadyExist() {
        User user = User.create("재영", ZoneId.of("Asia/Seoul"));
        users.save(user);
        AutomationSettings stored = new AutomationSettings(user.id(), AutomationMode.AUTOMATIC, Map.of(), 0.5);
        settings.save(stored);

        assertThat(getAutomationSettings.settingsFor(user.id())).isEqualTo(stored);
    }

    @Test
    void failsWhenTheUserDoesNotExist() {
        UUID gone = UUID.randomUUID();

        assertThatThrownBy(() -> getAutomationSettings.settingsFor(gone))
                .isInstanceOf(UserNotFoundException.class)
                .hasMessageContaining(gone.toString());
        assertThat(settings.findByUserId(gone)).isEmpty();
    }
}
