package com.jaeychoi.omnime.domain.interpretation.ai.split;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.function.Supplier;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.jaeychoi.omnime.domain.interpretation.ai.prompt.PromptCatalog;

/**
 * 모델에게 가는 지시문의 <b>완성된 글</b>이 스냅숏({@code prompt-snapshots/})과 한 글자도 다르지 않다. 스냅숏은 글을 Java 코드에서
 * {@code prompts/} 파일로 옮기기 전(2026-10-16)의 코드가 낸 글이다 — 옮기기가 글을 바꾸지 않았다는 증거이고, 조각 하나를 고쳐 다른
 * 지시문까지 흔드는 것을 막는다.
 *
 * <p>글을 일부러 고쳤으면 판 이름을 올리고 스냅숏도 고친다. PR에서 스냅숏의 차이가 모델에게 가는 글의 차이다.
 *
 * <p>값은 일부러 흔한 것과 다르게 둔다 — UTC 기준 시각(오프셋 {@code +00:00}), 방 묶음, {@code {…}}와 {@code %d}가 든 HINT.
 */
class PromptSnapshotTest {

    private static final ZonedDateTime SEOUL = ZonedDateTime.of(2026, 9, 28, 9, 0, 0, 0, ZoneId.of("Asia/Seoul"));
    private static final ZonedDateTime UTC = ZonedDateTime.of(2026, 10, 1, 23, 30, 0, 0, ZoneOffset.UTC);
    /** 유형 전용 추가 지시문을 잰 기준 시각(2026-10-16 시험, 엣지 50건과 같다). 스냅숏이 곧 잰 글이다. */
    private static final ZonedDateTime MEASURED = ZonedDateTime.of(2026, 10, 2, 10, 0, 0, 0, ZoneId.of("Asia/Seoul"));

    private static final String HINT = "내일 말고 \"모레\"야 {maxSteps} %d";

    static Stream<Arguments> prompts() {
        return Stream.of(
                prompt("router", () -> SplitPrompts.router(PromptCatalog.bundled(), null)),
                prompt("router-hint", () -> SplitPrompts.router(PromptCatalog.bundled(), HINT)),
                prompt("room-router-hint", () -> SplitPrompts.roomRouter(PromptCatalog.bundled(), HINT)),
                prompt("create", () -> SplitPrompts.create(PromptCatalog.bundled(), SEOUL, 10, 500, 3, false, null)),
                prompt(
                        "create-room-hint",
                        () -> SplitPrompts.create(PromptCatalog.bundled(), UTC, 7, 300, 5, true, HINT)),
                prompt("modify", () -> SplitPrompts.modify(PromptCatalog.bundled(), SEOUL, 3, false, null)),
                prompt("modify-room-hint", () -> SplitPrompts.modify(PromptCatalog.bundled(), UTC, 4, true, HINT)),
                prompt(
                        "modify-picked",
                        () -> SplitPrompts.modify(PromptCatalog.bundled(), SEOUL, 3, false, true, null)),
                prompt("view", () -> SplitPrompts.view(PromptCatalog.bundled(), SEOUL, null)),
                prompt("view-hint", () -> SplitPrompts.view(PromptCatalog.bundled(), UTC, HINT)),
                prompt("analyze-plain", () -> AnalyzePrompt.text(PromptCatalog.bundled(), "PLAIN", 10, 3)),
                prompt("analyze-todo", () -> AnalyzePrompt.text(PromptCatalog.bundled(), "TODO", 10, 3)),
                prompt("analyze-itinerary", () -> AnalyzePrompt.text(PromptCatalog.bundled(), "ITINERARY", 10, 3)),
                prompt("analyze-challenge", () -> AnalyzePrompt.text(PromptCatalog.bundled(), "CHALLENGE", 10, 3)),
                prompt("analyze-anniversary", () -> AnalyzePrompt.text(PromptCatalog.bundled(), "ANNIVERSARY", 10, 3)),
                prompt("analyze-other", () -> AnalyzePrompt.text(PromptCatalog.bundled(), null, 4, 2)),
                prompt("create-plain", () -> createFor("PLAIN", false)),
                prompt("create-plain-repeat", () -> createFor("PLAIN", true)),
                prompt("create-todo", () -> createFor("TODO", false)),
                prompt("create-challenge", () -> createFor("CHALLENGE", false)),
                prompt("create-anniversary", () -> createFor("ANNIVERSARY", false)),
                prompt("create-itinerary", () -> createFor("ITINERARY", false)),
                // @으로 모임을 고른 새 일정 — 모임 조각이 HINT보다 앞이다(바뀌는 값은 맨 뒤). 잰 글(2026-10-23 v2)과 같다.
                prompt(
                        "create-plain-team",
                        () -> SplitPrompts.createFor(
                                PromptCatalog.bundled(), "PLAIN", false, MEASURED, 10, 500, 3, true, null)),
                prompt(
                        "create-team-hint",
                        () -> SplitPrompts.create(PromptCatalog.bundled(), UTC, 7, 300, 5, false, true, HINT)));
    }

    private static String createFor(String kind, boolean repeats) {
        return SplitPrompts.createFor(PromptCatalog.bundled(), kind, repeats, MEASURED, 10, 500, 3, null);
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
