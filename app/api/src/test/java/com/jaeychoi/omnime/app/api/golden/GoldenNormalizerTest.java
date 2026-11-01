package com.jaeychoi.omnime.app.api.golden;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** 응답 대조의 정규화 규칙과 비교기 — 흔들리는 값만 지우고 진짜 차이는 남기는지. */
class GoldenNormalizerTest {

    private static final LocalDate ANCHOR = LocalDate.parse("2026-11-01");
    private static final Instant STARTED = Instant.parse("2026-11-01T00:30:00Z");
    private static final Instant FINISHED = Instant.parse("2026-11-01T00:31:00Z");

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void datesAndMomentsBecomeDaysFromTheAnchorAndCaptureTimeBecomesNow() throws Exception {
        JsonNode normalized = normalizer()
                .normalize(
                        json.readTree(
                                """
                        {"date": "2026-11-04", "startAt": "2026-11-04T09:00:00+09:00", "endAt": "2026-10-31T15:00:00Z",
                         "precise": "2026-11-04T00:00:00.120Z", "timestamp": "2026-11-01T00:30:41.123456Z",
                         "text": "근무 2026-11-02 · 2026-11-02T07:00:00+09:00 시작", "wall": "2026-11-02T20:00 (Mon)"}
                        """));

        assertThat(normalized.path("date").asText()).isEqualTo("D+3");
        assertThat(normalized.path("startAt").asText()).isEqualTo("D+3 09:00:00");
        assertThat(normalized.path("endAt").asText()).isEqualTo("D+0 00:00:00");
        assertThat(normalized.path("precise").asText()).isEqualTo("D+3 09:00:00.12");
        assertThat(normalized.path("timestamp").asText()).isEqualTo("<now>");
        assertThat(normalized.path("text").asText()).isEqualTo("근무 D+1 · D+1 07:00:00 시작");
        assertThat(normalized.path("wall").asText())
                .as("오프셋 없는 벽시계 시각은 그대로 읽는다")
                .isEqualTo("D+1 20:00 (Mon)");
    }

    @Test
    void fixtureIdsStayAndNewIdsAreNumberedByFirstAppearance() throws Exception {
        JsonNode normalized = normalizer()
                .normalize(
                        json.readTree(
                                """
                        {"a": "5c000000-0000-4000-8000-000000000101", "b": "01a19472-52d5-7174-856c-8f122bb44c9d",
                         "c": "01a19473-0000-7000-8000-000000000000", "d": "01A19472-52D5-7174-856C-8F122BB44C9D"}
                        """));

        assertThat(normalized.path("a").asText()).isEqualTo("5c000000-0000-4000-8000-000000000101");
        assertThat(normalized.path("b").asText()).isEqualTo("<id#1>");
        assertThat(normalized.path("c").asText()).isEqualTo("<id#2>");
        assertThat(normalized.path("d").asText()).as("같은 id는 같은 번호").isEqualTo("<id#1>");
    }

    @Test
    void keyOrderIsIgnoredButArrayOrderAndValuesAreNot() throws Exception {
        GoldenNormalizer one = normalizer();
        GoldenNormalizer two = normalizer();

        JsonNode left = one.normalize(json.readTree("{\"x\": 1, \"y\": [1, 2], \"z\": \"{\\\"b\\\":1,\\\"a\\\":2}\"}"));
        JsonNode reordered =
                two.normalize(json.readTree("{\"z\": \"{\\\"a\\\":2,\\\"b\\\":1}\", \"y\": [1, 2], \"x\": 1}"));
        JsonNode swapped = normalizer()
                .normalize(json.readTree("{\"x\": 1, \"y\": [2, 1], \"z\": \"{\\\"a\\\":2,\\\"b\\\":1}\"}"));
        JsonNode changed = normalizer()
                .normalize(json.readTree("{\"x\": 2, \"y\": [1, 2], \"z\": \"{\\\"a\\\":2,\\\"b\\\":1}\"}"));

        assertThat(GoldenNormalizer.differences(left, reordered))
                .as("칸 차례·글 속 JSON의 칸 차례")
                .isEmpty();
        assertThat(GoldenNormalizer.differences(left, swapped)).containsExactly("$.y[0]: 1 → 2", "$.y[1]: 2 → 1");
        assertThat(GoldenNormalizer.differences(left, changed)).containsExactly("$.x: 1 → 2");
    }

    @Test
    void theComparerReportsChangedMissingAndExtraFiles(@TempDir Path dir) throws IOException {
        Path baseline = capture(dir.resolve("a"), "2026-11-01T00:30:10Z");
        Path result = capture(dir.resolve("b"), "2026-11-01T00:30:50Z");
        write(
                baseline,
                "http/u01/one.json",
                "{\"status\": 200, \"body\": {\"title\": \"치과\", \"at\": \"2026-11-02\"}}");
        write(result, "http/u01/one.json", "{\"body\": {\"at\": \"2026-11-02\", \"title\": \"치과\"}, \"status\": 200}");
        write(baseline, "http/u01/two.json", "{\"status\": 200, \"body\": [1]}");
        write(result, "http/u01/two.json", "{\"status\": 404, \"body\": [1]}");
        write(baseline, "http/u01/gone.json", "{}");
        write(result, "http/u01/new.json", "{}");

        GoldenCompare.Outcome outcome = GoldenCompare.compare(baseline, result);

        assertThat(outcome.same()).isFalse();
        assertThat(outcome.compared()).isEqualTo(2);
        assertThat(outcome.differing()).containsExactly("http/u01/two.json");
        assertThat(outcome.onlyInBaseline()).containsExactly("http/u01/gone.json");
        assertThat(outcome.onlyInResult()).containsExactly("http/u01/new.json");
        assertThat(outcome.report()).contains("$.status: 200 → 404");
    }

    @Test
    void identicalCapturesTakenAtDifferentTimesAreTheSame(@TempDir Path dir) throws IOException {
        Path baseline = capture(dir.resolve("a"), "2026-11-01T00:30:10Z");
        Path result = capture(dir.resolve("b"), "2026-11-01T05:00:10Z");
        write(
                baseline,
                "http/u01/error.json",
                "{\"status\": 404, \"body\": {\"timestamp\": \"2026-11-01T00:30:20Z\"}}");
        write(result, "http/u01/error.json", "{\"status\": 404, \"body\": {\"timestamp\": \"2026-11-01T05:00:20Z\"}}");

        assertThat(GoldenCompare.compare(baseline, result).same()).isTrue();
    }

    private GoldenNormalizer normalizer() {
        return new GoldenNormalizer(ANCHOR, STARTED, FINISHED, ZoneId.of("Asia/Seoul"));
    }

    private Path capture(Path dir, String startedAt) throws IOException {
        Files.createDirectories(dir);
        Instant started = Instant.parse(startedAt);
        write(
                dir,
                GoldenCompare.META,
                "{\"anchor\": \"2026-11-01\", \"zone\": \"Asia/Seoul\", \"startedAt\": \"" + started
                        + "\", \"finishedAt\": \"" + started.plusSeconds(30) + "\"}");
        return dir;
    }

    private static void write(Path dir, String name, String content) throws IOException {
        Path file = dir.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
}
