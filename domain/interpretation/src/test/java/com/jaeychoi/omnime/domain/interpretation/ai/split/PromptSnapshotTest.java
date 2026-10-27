package com.jaeychoi.omnime.domain.interpretation.ai.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;

/**
 * 분석 에이전트가 말 끝에 싣는 <b>종류 단락의 완성된 글</b>이 스냅숏({@code prompt-snapshots/})과 한 글자도 다르지 않다. 스냅숏은
 * 옛 분석 지시문 전체 글(2026-10-16)에서 그 종류 단락만 떼어 낸 것이다 — 조각 하나를 고쳐 다른 종류까지 흔드는 것을 막는다.
 *
 * <p>글을 일부러 고쳤으면 판 이름을 올리고 스냅숏도 고친다. PR에서 스냅숏의 차이가 모델에게 가는 글의 차이다.
 */
class PromptSnapshotTest {

    static Stream<Arguments> prompts() {
        return Stream.of(
                prompt("analyze-plain", () -> AnalyzePrompt.section(PromptCatalog.bundled(), "PLAIN", 10, 3)),
                prompt("analyze-todo", () -> AnalyzePrompt.section(PromptCatalog.bundled(), "TODO", 10, 3)),
                prompt("analyze-itinerary", () -> AnalyzePrompt.section(PromptCatalog.bundled(), "ITINERARY", 10, 3)),
                prompt("analyze-challenge", () -> AnalyzePrompt.section(PromptCatalog.bundled(), "CHALLENGE", 10, 3)),
                prompt(
                        "analyze-anniversary",
                        () -> AnalyzePrompt.section(PromptCatalog.bundled(), "ANNIVERSARY", 10, 3)),
                // 모르는 종류는 PLAIN 단락이다.
                prompt("analyze-other", () -> AnalyzePrompt.section(PromptCatalog.bundled(), null, 4, 2)));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("prompts")
    void theTextIsTheSnapshot(String name, Supplier<String> prompt) throws IOException {
        assertThat(prompt.get()).isEqualTo(snapshot(name));
    }

    private static Arguments prompt(String name, Supplier<String> prompt) {
        return Arguments.of(name, prompt);
    }

    private static String snapshot(String name) throws IOException {
        try (InputStream in =
                PromptSnapshotTest.class.getClassLoader().getResourceAsStream("prompt-snapshots/" + name + ".txt")) {
            assertThat(in).as("snapshot " + name).isNotNull();
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
