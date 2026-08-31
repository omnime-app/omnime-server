package com.jaeychoi.omnime.infrastructure.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

/**
 * 모델 파일을 실제로 받아 돌린다. 기본으로는 돌지 않는다 — 100MB가 넘는 내려받기가 붙어 있어 매
 * 빌드에서 하기에는 무겁다. {@code EMBEDDING_MODEL_TEST=1}을 주면 돈다.
 *
 * <p>이 테스트가 지키는 것은 "모델이 뜬다"가 아니라 <b>점수가 실제로 갈린다</b>이다. 차원만 맞고
 * 일정과 잡담이 갈리지 않으면 관문은 조용히 아무 일도 하지 않는 부품이 된다.
 */
@EnabledIfEnvironmentVariable(named = "EMBEDDING_MODEL_TEST", matches = "1")
class LocalEmbeddingGatewayTest {

    private final LocalEmbeddingGateway gateway = new LocalEmbeddingGateway(new AiProperties.Embedding(
            "multilingual-e5-small",
            System.getProperty("user.home") + "/.omnime/models/multilingual-e5-small",
            "intfloat/multilingual-e5-small",
            "onnx/model_qint8_avx512_vnni.onnx",
            384,
            256));

    @Test
    void producesVectorsOfTheDimensionTheColumnExpects() {
        List<Float> vector = gateway.embed("내일 오후 3시에 강남에서 고객사 미팅");

        assertThat(vector).hasSize(384);
        assertThat(norm(vector)).isCloseTo(1.0, org.assertj.core.data.Offset.offset(0.001));
    }

    @Test
    void separatesScheduleTalkFromChitchat() {
        List<String> schedule = List.of(
                "내일 오후 3시에 회의합시다",
                "금요일 저녁에 회식 어때요?",
                "9월 15일 신입생 오리엔테이션 안내드립니다",
                "다음 주 월요일까지 제출해 주세요",
                "약속 시간을 좀 미룰 수 있을까요?",
                "이번 주말에 같이 밥 먹자",
                "세미나는 2시부터 대강당에서 진행됩니다",
                "회의 일정 잡아서 캘린더로 공유드릴게요",
                "예약이 확정되었습니다. 방문 일자를 확인해 주세요",
                "내일 모임은 취소됐어요",
                "회의가 4시로 변경되었습니다",
                "장소가 3층 회의실로 바뀌었습니다");
        List<String> chitchat = List.of(
                "ㅋㅋㅋㅋㅋ 진짜 웃기다",
                "아니 그게 말이 돼?",
                "밥 먹었어?",
                "이거 봤어? 링크 보낼게",
                "ㅇㅇ 알겠어",
                "오늘도 고생하셨습니다",
                "좋은 아침입니다!",
                "넵 확인했습니다 감사합니다",
                "그러게요 ㅎㅎ",
                "점심 뭐 드셨어요?",
                "사진 잘 나왔네요",
                "주말 잘 보내세요");

        List<List<Float>> scheduleVectors = gateway.embedAll(schedule);
        List<List<Float>> chitchatVectors = gateway.embedAll(chitchat);

        System.out.println("\n=== 앵커 대비 점수 (일정 최대 유사도 − 잡담 최대 유사도) ===");
        for (String text : List.of(
                "내일 3시에 회의합시다",
                "회의가 4시로 변경되었습니다",
                "그날 모임 취소됐대",
                "다음 주 월요일까지 제출해 주세요",
                "ㅋㅋㅋ",
                "아니 진짜?",
                "ㅇㅇ 알겠어",
                "점심 뭐 드셨어요?",
                "오늘 회의 재밌었어요",
                "사진 잘 나왔네요")) {
            List<Float> vector = gateway.embed(text);
            double best = maxCosine(vector, scheduleVectors);
            double worst = maxCosine(vector, chitchatVectors);
            System.out.printf("%-28s 일정 %.4f  잡담 %.4f  점수 %+.4f%n", text, best, worst, best - worst);
        }

        // 실제로 쓰는 임계값이다. 이 두 수가 무엇을 가르는지가 여기서 눈에 보여야 한다.
        double keep = -0.03;
        double interpret = 0.05;

        for (String text : List.of("내일 3시에 회의합시다", "회의가 4시로 변경되었습니다", "그날 모임 취소됐대", "다음 주 월요일까지 제출해 주세요")) {
            assertThat(score(gateway.embed(text), scheduleVectors, chitchatVectors))
                    .as("일정 얘기는 해석까지 간다: %s", text)
                    .isGreaterThan(interpret);
        }

        for (String text : List.of("ㅋㅋㅋ", "아니 진짜?", "ㅇㅇ 알겠어", "점심 뭐 드셨어요?", "사진 잘 나왔네요")) {
            assertThat(score(gateway.embed(text), scheduleVectors, chitchatVectors))
                    .as("명백한 잡담은 저장도 되지 않는다: %s", text)
                    .isLessThan(keep);
        }

        // 일정처럼 생겼지만 일정이 아닌 문장. 남기되 AI로는 보내지 않는 자리가 실제로 있어야
        // 관문을 둘로 나눈 것이 뜻을 갖는다.
        double ambiguous = score(gateway.embed("오늘 회의 재밌었어요"), scheduleVectors, chitchatVectors);
        assertThat(ambiguous).isBetween(keep, interpret);
    }

    private static double score(List<Float> vector, List<List<Float>> schedule, List<List<Float>> chitchat) {
        return maxCosine(vector, schedule) - maxCosine(vector, chitchat);
    }

    private static double maxCosine(List<Float> vector, List<List<Float>> against) {
        return against.stream()
                .mapToDouble(other -> cosine(vector, other))
                .max()
                .orElseThrow();
    }

    private static double cosine(List<Float> left, List<Float> right) {
        double dot = 0;
        for (int i = 0; i < left.size(); i++) {
            dot += left.get(i) * right.get(i);
        }
        return dot / (norm(left) * norm(right));
    }

    private static double norm(List<Float> vector) {
        double sum = 0;
        for (float value : vector) {
            sum += value * value;
        }
        return Math.sqrt(sum);
    }
}
