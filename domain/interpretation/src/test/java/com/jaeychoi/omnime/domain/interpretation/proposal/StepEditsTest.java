package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

class StepEditsTest {

    private static final List<StepLine> CURRENT =
            List.of(new StepLine("자료조사", true), new StepLine("슬라이드 초안", false), new StepLine("빨래 개기", false));

    @Test
    void findsTheSameWordsIgnoringSpaces() {
        assertThat(StepEdits.find("자료 조사", CURRENT)).contains("자료조사");
    }

    @Test
    void findsTheOneLineThatHoldsTheWords() {
        assertThat(StepEdits.find("빨래", CURRENT)).contains("빨래 개기");
    }

    /** 둘 다 걸리는 말로 하나를 집는 것은 동전 던지기다. 틀리면 엉뚱한 줄이 지워진다. */
    @Test
    void picksNothingWhenTwoLinesMatch() {
        List<StepLine> twins = List.of(new StepLine("빨래 개기", false), new StepLine("빨래 널기", false));

        assertThat(StepEdits.find("빨래", twins)).isEmpty();
    }

    @Test
    void anExactMatchWinsOverLinesThatMerelyContainTheWords() {
        List<StepLine> lines = List.of(new StepLine("빨래", false), new StepLine("빨래 개기", false));

        assertThat(StepEdits.find("빨래", lines)).contains("빨래");
    }

    /** 글자를 고쳤다고 한 일을 지우지 않는다. */
    @Test
    void renamingKeepsWhatWasDone() {
        StepEdits edits = new StepEdits(List.of(new StepRename("자료조사", "자료 모으기")), List.of(), List.of(), List.of());

        assertThat(edits.applyTo(CURRENT, List.of())).first().isEqualTo(new StepLine("자료 모으기", true));
    }

    @Test
    void removesChecksAndAddsInOnePass() {
        StepEdits edits = new StepEdits(List.of(), List.of("빨래 개기"), List.of("슬라이드 초안"), List.of("자료조사"));

        assertThat(edits.applyTo(CURRENT, List.of("리허설", "자료조사")))
                .containsExactly(
                        new StepLine("자료조사", false), new StepLine("슬라이드 초안", true), new StepLine("리허설", false));
    }

    @Test
    void reportsTheWordsItCouldNotFind() {
        StepEdits said = new StepEdits(List.of(), List.of("빨래", "없는 줄"), List.of(), List.of());

        StepEdits.Matched matched = said.matchAgainst(CURRENT);

        assertThat(matched.edits().removals()).containsExactly("빨래 개기");
        assertThat(matched.unmatched()).containsExactly("없는 줄");
    }
}
