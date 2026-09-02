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

    /** 공유하기는 어느 앱에서 왔는지 알 수 없어 경로 하나로만 남는다. 모달리티는 따로 유도한다. */
    @Test
    void sharedInputCarriesTheEntryPointInsteadOfTheModality() {
        assertThat(InterpretationSource.userSubmitted(InterpretationEntryPoint.SHARE, InterpretationInputKind.TEXT)
                        .value())
                .isEqualTo("share");
        assertThat(InterpretationSource.userSubmitted(InterpretationEntryPoint.SHARE, InterpretationInputKind.IMAGE)
                        .value())
                .as("공유한 것이 사진이어도 출처는 경로다")
                .isEqualTo("share");
        assertThat(InterpretationSource.userSubmitted(InterpretationEntryPoint.DIRECT, InterpretationInputKind.IMAGE)
                        .value())
                .isEqualTo("image");
    }

    /** 기록은 사용자가 스스로 보낸 것만 담는다. 공유가 빠지면 공유로 넣은 요청이 기록에서 사라진다. */
    @Test
    void userSubmittedValuesCoverEveryPathTheUserCanSendOn() {
        assertThat(InterpretationSource.userSubmittedValues()).containsExactlyInAnyOrder("text", "image", "share");
    }

    /**
     * 연동 출처는 서버가 받아 둔 메시지에서만 나온다. 요청이 그것을 자칭할 수 있으면 유사도 판정이
     * 지어낸 출처를 믿고 남의 일정을 가리킨다.
     */
    @Test
    void letsARequestClaimTheSharePathAndNothingElse() {
        assertThat(InterpretationEntryPoint.claimed("share")).isEqualTo(InterpretationEntryPoint.SHARE);
        assertThat(InterpretationEntryPoint.claimed("SHARE")).isEqualTo(InterpretationEntryPoint.SHARE);
        assertThat(InterpretationEntryPoint.claimed("slack"))
                .as("연동 출처를 자칭해도 앱 안 입력이다")
                .isEqualTo(InterpretationEntryPoint.DIRECT);
        assertThat(InterpretationEntryPoint.claimed(null)).isEqualTo(InterpretationEntryPoint.DIRECT);
        assertThat(InterpretationEntryPoint.claimed("")).isEqualTo(InterpretationEntryPoint.DIRECT);
    }

    @Test
    void rejectsASourceThatIsEmptyAfterNormalization() {
        assertThatThrownBy(() -> InterpretationSource.of(null))
                .isInstanceOf(InvalidInterpretationSourceException.class);
        assertThatThrownBy(() -> InterpretationSource.of("  "))
                .isInstanceOf(InvalidInterpretationSourceException.class);
    }
}
