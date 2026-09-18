package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.provider.IntegrationProvider;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderKind;
import com.jaeychoi.omnime.domain.integration.provider.IntegrationProviderRepository;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;
import com.jaeychoi.omnime.domain.user.automation.InvalidInputSourceKeyException;

/**
 * 출처 키가 열린 뒤 실재 여부를 확인하는 유일한 지점이다. 여기서 새면 오타가 그대로 저장돼 사용자는
 * 설정을 바꿨다고 믿지만 아무 일도 일어나지 않는다.
 */
class KnownInputSourceKeysTest {

    private final KnownInputSourceKeys inputSourceKeys = new KnownInputSourceKeys(new StubProviders());

    @Test
    void acceptsAProviderKeyFromTheCatalog() {
        assertThat(inputSourceKeys.resolve("slack")).isEqualTo(InputSourceKey.of("slack"));
    }

    @Test
    void acceptsAProviderKeySentInUppercase() {
        assertThat(inputSourceKeys.resolve("WEBEX"))
                .as("iOS가 enum 시절의 대문자를 그대로 보낸다")
                .isEqualTo(InputSourceKey.of("webex"));
        assertThat(inputSourceKeys.resolve(" Webex ").value()).isEqualTo("webex");
    }

    @Test
    void acceptsADirectInputKindEvenThoughItIsNotAProvider() {
        assertThat(inputSourceKeys.resolve("TEXT").value()).isEqualTo("text");
        assertThat(inputSourceKeys.resolve("image").value()).isEqualTo("image");
    }

    @Test
    void acceptsShareBecauseItIsARealDoorIntoTheApp() {
        assertThat(inputSourceKeys.resolve("SHARE").value())
                .as("공유 시트로 들어오는 길은 실제로 동작한다. 연동도 모달리티도 아니라 세 번째 갈래다")
                .isEqualTo("share");
    }

    @Test
    void acceptsVoiceBecauseItIsADoorTheUserCanSetAModeFor() {
        assertThat(inputSourceKeys.resolve("VOICE").value())
                .as("기기가 받아쓴 음성은 글로 오지만, 사용자는 음성에만 다른 자동화 모드를 걸 수 있다")
                .isEqualTo("voice");
        assertThat(inputSourceKeys.resolve("voice").value()).isEqualTo("voice");
    }

    @Test
    void rejectsAudioBecauseVoiceInputWasNeverImplemented() {
        assertThatThrownBy(() -> inputSourceKeys.resolve("AUDIO"))
                .as("설정만 있고 기능이 없던 출처는 더 이상 받지 않는다")
                .isInstanceOf(UnknownInputSourceKeyException.class);
    }

    @Test
    void acceptsAProviderThatIsInTheCatalogButNotYetConnectable() {
        assertThat(inputSourceKeys.resolve("discord").value())
                .as("연결하기 전에 자동화 모드를 미리 정해 두는 것을 막지 않는다")
                .isEqualTo("discord");
    }

    @Test
    void rejectsAKeyThatIsNeitherAProviderNorADirectInputKind() {
        assertThatThrownBy(() -> inputSourceKeys.resolve("gmail"))
                .isInstanceOf(UnknownInputSourceKeyException.class)
                .hasMessageContaining("gmail");
    }

    @Test
    void rejectsABlankKey() {
        assertThatThrownBy(() -> inputSourceKeys.resolve("   ")).isInstanceOf(InvalidInputSourceKeyException.class);
    }

    /** 카탈로그는 소문자 키를 PK로 쓴다(V21). 조회도 소문자 기준이다. */
    private static final class StubProviders implements IntegrationProviderRepository {

        private static final List<IntegrationProvider> PROVIDERS = List.of(
                new IntegrationProvider("webex", IntegrationProviderKind.MESSENGER, "Webex", null, true, null, null, 0),
                new IntegrationProvider(
                        "slack", IntegrationProviderKind.MESSENGER, "Slack", null, false, null, null, 1),
                new IntegrationProvider(
                        "discord", IntegrationProviderKind.MESSENGER, "Discord", null, false, null, null, 2));

        @Override
        public List<IntegrationProvider> findAllByKind(IntegrationProviderKind kind) {
            return PROVIDERS.stream()
                    .filter(provider -> provider.kind() == kind)
                    .toList();
        }

        @Override
        public Optional<IntegrationProvider> findByKey(String key) {
            return PROVIDERS.stream()
                    .filter(provider -> provider.key().equals(key))
                    .findFirst();
        }
    }
}
