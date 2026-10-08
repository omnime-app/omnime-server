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

    @Test
    void remembersWherePiecesWereSplit() {
        NormalizedText text = NormalizedText.of("오후 5시, 발표!");

        assertThat(text.value()).isEqualTo("오후5시발표");
        assertThat(text.pieceStarts()).containsExactly(2, 4);
    }

    @Test
    void aWordAcrossPiecesCountsOnlyWhenThePiecesSpellExactlyThatWord() {
        NormalizedText word = NormalizedText.of("시발");

        assertThat(NormalizedText.of("시 발").contains(word)).isTrue();
        assertThat(NormalizedText.of("야 시.발 진짜").contains(word)).isTrue();
        assertThat(NormalizedText.of("오후 5시 발표").contains(word))
                .as("앞 조각의 끝과 뒤 조각의 처음")
                .isFalse();
        assertThat(NormalizedText.of("세 시 발표").contains(word)).as("뒤 조각이 더 길다").isFalse();
        assertThat(NormalizedText.of("5시 발").contains(word)).as("앞 조각이 더 길다").isFalse();
    }

    @Test
    void aWordInsideOnePieceAlwaysCounts() {
        assertThat(NormalizedText.of("개시발 놈").contains(NormalizedText.of("시발"))).isTrue();
        assertThat(NormalizedText.of("total bullshit").contains(NormalizedText.of("shit")))
                .isTrue();
    }

    @Test
    void emojiAndInvisibleSeparatorsSplitPiecesLikeSpaces() {
        NormalizedText word = NormalizedText.of("시발");

        assertThat(NormalizedText.of("시🔥발").contains(word)).isTrue();
        assertThat(NormalizedText.of("시\u200B발").contains(word)).isTrue();
        assertThat(NormalizedText.of("5시🔥발표").contains(word)).isFalse();
    }
}
