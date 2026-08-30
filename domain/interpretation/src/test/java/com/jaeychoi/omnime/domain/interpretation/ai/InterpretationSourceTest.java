package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;

/**
 * {@code domain:user}의 입력 출처 키와 같은 규칙으로 정규화한다. 두 도메인이 서로를 모르는 채로 같은
 * 값을 주고받으므로 규칙이 어긋나면 {@code app:api}의 변환이 조용히 다른 키를 만든다.
 */
class InterpretationSourceTest {

    @Test
    void lowercasesTheValueAndStripsWhitespace() {
        assertThat(InterpretationSource.of("SLACK").value()).isEqualTo("slack");
        assertThat(InterpretationSource.of("  Webex ").value()).isEqualTo("webex");
    }

    @Test
    void directSourcesAreTheLowercasedModalityNames() {
        assertThat(InterpretationSource.direct(InterpretationInputKind.TEXT).value())
                .isEqualTo("text");
        assertThat(InterpretationSource.direct(InterpretationInputKind.IMAGE).value())
                .isEqualTo("image");
    }

    @Test
    void rejectsASourceThatIsEmptyAfterNormalization() {
        assertThatThrownBy(() -> InterpretationSource.of(null))
                .isInstanceOf(InvalidInterpretationSourceException.class);
        assertThatThrownBy(() -> InterpretationSource.of("  "))
                .isInstanceOf(InvalidInterpretationSourceException.class);
    }
}
