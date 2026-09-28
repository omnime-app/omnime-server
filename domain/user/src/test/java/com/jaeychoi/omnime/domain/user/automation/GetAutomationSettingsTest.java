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

        assertThat(result.defaultMode())
                .as("처음 쓰는 사람도 자동이 기본이다. 조용히 틀리는 길은 신뢰도 하한과 취소 확인이 막는다")
                .isEqualTo(AutomationMode.AUTOMATIC);
        assertThat(result.minimumConfidence()).isEqualTo(0.85);
        assertThat(result.sourceOverrides())
                .as("재정의를 미리 깔지 않는다. 고른 모드가 곧 모든 출처에 적용된다")
                .isEmpty();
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
