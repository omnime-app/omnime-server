package com.jaeychoi.omnime.domain.user;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * 키가 열려 있는 대신 정규화가 유일한 방어선이다. 같은 출처가 두 키로 갈라지면 재정의가 조용히
 * 무시되므로 어떤 경로로 만들어도 한 값이 되는 것을 고정한다.
 */
class InputSourceKeyTest {

    @Test
    void lowercasesTheValue() {
        assertThat(InputSourceKey.of("SLACK").value()).isEqualTo("slack");
        assertThat(InputSourceKey.of("Gmail").value()).isEqualTo("gmail");
    }

    @Test
    void stripsWhitespace() {
        assertThat(InputSourceKey.of("  webex  ").value()).isEqualTo("webex");
        assertThat(InputSourceKey.of("google\tcalendar").value()).isEqualTo("googlecalendar");
    }

    @Test
    void treatsKeysThatDifferOnlyInCaseOrWhitespaceAsTheSameKey() {
        assertThat(InputSourceKey.of("SLACK")).isEqualTo(InputSourceKey.of(" slack "));
        assertThat(InputSourceKey.of("SLACK")).hasSameHashCodeAs(InputSourceKey.of("slack"));
    }

    @Test
    void directInputKeysAreTheLowercasedModalityNames() {
        assertThat(InputSourceKey.direct(DirectInputKind.TEXT).value()).isEqualTo("text");
        assertThat(InputSourceKey.direct(DirectInputKind.IMAGE).value()).isEqualTo("image");
        assertThat(InputSourceKey.direct(DirectInputKind.AUDIO).value()).isEqualTo("audio");
        assertThat(InputSourceKey.of("TEXT")).isEqualTo(InputSourceKey.direct(DirectInputKind.TEXT));
    }

    @Test
    void rejectsAKeyThatIsEmptyAfterNormalization() {
        assertThatThrownBy(() -> InputSourceKey.of(null)).isInstanceOf(InvalidInputSourceKeyException.class);
        assertThatThrownBy(() -> InputSourceKey.of("")).isInstanceOf(InvalidInputSourceKeyException.class);
        assertThatThrownBy(() -> InputSourceKey.of("   ")).isInstanceOf(InvalidInputSourceKeyException.class);
    }

    @Test
    void acceptsAKeyThisModuleHasNeverHeardOf() {
        assertThat(InputSourceKey.of("gmail").value())
                .as("새 제공자를 붙일 때 domain:user는 바뀌지 않아야 한다")
                .isEqualTo("gmail");
    }
}
