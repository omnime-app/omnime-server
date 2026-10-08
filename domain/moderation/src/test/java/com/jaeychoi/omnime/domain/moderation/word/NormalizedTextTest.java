package com.jaeychoi.omnime.domain.moderation.word;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class NormalizedTextTest {

    @Test
    void dropsSpacesAndPunctuationBetweenLetters() {
        assertThat(NormalizedText.of("시.발 놈").value()).isEqualTo("시발놈");
        assertThat(NormalizedText.of("f u-c_k!").value()).isEqualTo("fuck");
    }

    @Test
    void foldsCaseAndFullWidthLetters() {
        assertThat(NormalizedText.of("ＦｕＣＫ").value()).isEqualTo("fuck");
    }

    @Test
    void keepsCompatibilityJamoAsTyped() {
        assertThat(NormalizedText.of("ㅅ ㅂ").value()).isEqualTo("ㅅㅂ");
    }

    @Test
    void composesDecomposedHangulBeforeComparing() {
        String decomposed = java.text.Normalizer.normalize("병신", java.text.Normalizer.Form.NFD);

        assertThat(NormalizedText.of(decomposed).value()).isEqualTo("병신");
    }

    @Test
    void emptyWordMatchesNothing() {
        assertThat(NormalizedText.of("아무 말").contains(NormalizedText.of(" ."))).isFalse();
    }
}
