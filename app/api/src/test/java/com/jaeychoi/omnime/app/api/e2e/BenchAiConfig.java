package com.jaeychoi.omnime.app.api.e2e;

import java.util.List;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.jaeychoi.omnime.domain.interpretation.ai.AiGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.AiResponse;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;

/**
 * 실측이 재려는 것은 <b>결과를 앱까지 나르는 길</b>이지 모델의 속도가 아니다. 그래서 AI를 대역으로
 * 바꾼다 — 외부 호출을 하나도 내보내지 않고, 대신 걸리는 시간을 못 박아 둔다.
 *
 * <p><b>지연을 0으로 두지 않는다.</b> 즉시 끝나는 잡으로 재면 접수 응답이 돌아오기도 전에 결과가
 * 나와 있어, 두 길의 차이가 아니라 경쟁 조건을 재게 된다. 실제 관측치가 1.2~7.7초이므로 그 아래쪽에
 * 맞춘 구간에서 흔든다.
 */
@TestConfiguration
class BenchAiConfig {

    /**
     * 대역이 무는 시간의 아래위. 실측 결과에 그대로 인용되므로 한 곳에만 적는다.
     *
     * <p><b>고정이 아니라 구간인 이유는 실제 모델이 그렇기 때문이다.</b> 매번 같은 시간이 걸리면
     * 폴링의 다음 질문 시각과 잡이 끝나는 시각이 늘 같은 간격으로 만나, 폴링에 유리하거나 불리한
     * 한 가지 경우만 재게 된다. 흔들어야 그 만남이 골고루 흩어진다.
     */
    static final long AI_MIN_LATENCY_MILLIS = Long.getLong("omnime.bench.ai.min", 1_000);

    static final long AI_MAX_LATENCY_MILLIS = Long.getLong("omnime.bench.ai.max", 2_000);

    /**
     * 모델이 답했다고 치는 본문. 생성 하나짜리라 대상 찾기(임베딩)를 타지 않는다 — 재는 것이
     * 전달 경로라 해석 안에서 갈래가 늘어날 이유가 없다.
     */
    private static final String CANNED_RESPONSE =
            """
            {"events":[{"action":"CREATE","confidence":0.95,
              "schedule":{"title":"실측용 회의","startAt":"2026-11-12T15:00:00+09:00",
                          "endAt":"2026-11-12T16:00:00+09:00","allDay":false,
                          "location":"회의실 A"}}],
             "truncated":false}
            """;

    /**
     * 대역이 실제로 몇 번 불렸는지 센다.
     *
     * <p><b>이 수가 표본 수와 같아야 실측이 성립한다.</b> 서버는 같은 지시문·같은 입력의 답을 10분
     * 붙잡아 두므로, 문장이 겹치면 뒤 회차가 앞 회차의 답을 그대로 받아 밀리초에 끝난다 — 그러면
     * 재고 있는 것이 전달 경로가 아니라 캐시가 된다. 실제로 첫 실측이 그렇게 나왔다.
     */
    static final AtomicInteger CALLS = new AtomicInteger();

    @Bean
    @Primary
    AiGateway benchAiGateway() {
        return request -> {
            CALLS.incrementAndGet();
            sleep();
            return new AiResponse(CANNED_RESPONSE, "bench-stub");
        };
    }

    /**
     * 임베딩까지 덮는 이유는 다르다. 지금 흐름이 이것을 부르지 않더라도, 켜 두면 컨텍스트를 띄우는
     * 것만으로 HuggingFace에서 모델을 받아 올 여지가 남는다 — 실측이 네트워크를 건드리면 그 수치는
     * 무엇을 잰 것인지 알 수 없다.
     */
    @Bean
    @Primary
    EmbeddingGateway benchEmbeddingGateway() {
        return new EmbeddingGateway() {
            @Override
            public String model() {
                return "bench-stub";
            }

            @Override
            public List<List<Float>> embedAll(List<String> texts, EmbeddingRole role) {
                return texts.stream().map(text -> List.of(1.0f)).toList();
            }
        };
    }

    private static void sleep() {
        try {
            Thread.sleep(ThreadLocalRandom.current().nextLong(AI_MIN_LATENCY_MILLIS, AI_MAX_LATENCY_MILLIS + 1));
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }
}
