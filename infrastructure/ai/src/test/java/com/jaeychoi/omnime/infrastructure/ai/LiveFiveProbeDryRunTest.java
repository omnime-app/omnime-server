package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;

/**
 * 실측 {@link LiveFiveProbe}를 <b>가짜 모델로</b> 돌려 본다. 실제 모델을 한 번도 부르지 않고, 다섯 입력을 한 번씩만 보내는지,
 * 실패하면 다시 시도하지 않고 멈추는지, 보고서에 읽어 낸 칸이 찍히는지를 본다.
 */
class LiveFiveProbeDryRunTest {

    private static final List<String> ANSWERS = List.of(
            "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.9,\"reference\":{\"scope\":\"ONE\",\"query\":\"주간 회의\"},"
                    + "\"changes\":{\"timeShiftMinutes\":30}}],\"truncated\":false}",
            "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.9,\"reference\":{\"scope\":\"ONE\",\"query\":\"치과\"},"
                    + "\"changes\":{\"newTitle\":\"스케일링\",\"category\":\"운동\"}}],\"truncated\":false}",
            "{\"events\":[{\"action\":\"UPDATE\",\"confidence\":0.9,\"reference\":{\"scope\":\"ONE\",\"recent\":true},"
                    + "\"changes\":{\"timeOfDay\":\"15:00\"}}],\"truncated\":false}",
            "{\"events\":[{\"action\":\"CANCEL\",\"confidence\":0.9,\"reference\":{\"scope\":\"ONE\",\"query\":\"주간 회의\","
                    + "\"from\":\"2026-09-21T00:00+09:00\",\"to\":\"2026-09-28T00:00+09:00\",\"occurrenceScope\":\"THIS\"}}],"
                    + "\"truncated\":false}",
            "{\"events\":[{\"action\":\"CREATE\",\"confidence\":0.9,\"schedule\":{\"title\":\"약속\","
                    + "\"startAt\":\"2026-09-25T14:00+09:00\",\"location\":\"강남\"}}],\"truncated\":false}");

    @Test
    void sendsEachInputOnceAndWritesWhatItRead(@TempDir Path dir) throws Exception {
        List<String> asked = new ArrayList<>();
        Path out = dir.resolve("live5.txt");

        int calls = LiveFiveProbe.run(
                request -> {
                    asked.add(request.text());
                    return new AiResponse(ANSWERS.get(asked.size() - 1), "fake-model");
                },
                "fake-model",
                out);

        assertThat(calls).isEqualTo(5);
        assertThat(asked)
                .containsExactly(
                        "주간 회의 30분 뒤로 미뤄줘",
                        "치과를 스케일링으로 바꾸고 운동으로 옮겨줘",
                        "방금 만든 거 3시로 바꿔줘",
                        "이번 주 주간 회의만 취소해줘",
                        "내일 오후 2시 강남에서 약속");
        String report = Files.readString(out);
        assertThat(report)
                .contains("prompt schedule-changes-2026-09-24")
                .contains("timeShiftMinutes=30")
                .contains("newTitle=스케일링 category=운동(matched)")
                .contains("pickedBy=RECENT_AI")
                .contains("occurrenceScope=THIS")
                .contains("type=CREATE")
                .contains("total calls: 5");
    }

    @Test
    void stopsAtTheFirstFailureWithoutRetrying(@TempDir Path dir) throws Exception {
        List<String> asked = new ArrayList<>();
        Path out = dir.resolve("live5.txt");

        int calls = LiveFiveProbe.run(
                request -> {
                    asked.add(request.text());
                    if (asked.size() == 2) {
                        throw new RetryableAiException("OpenRouter temporarily unavailable", null);
                    }
                    return new AiResponse(ANSWERS.getFirst(), "fake-model");
                },
                "fake-model",
                out);

        assertThat(calls).isEqualTo(2);
        assertThat(asked).hasSize(2);
        assertThat(Files.readString(out)).contains("ERROR (stopping, no retry)").contains("total calls: 2");
    }
}
