package com.jaeychoi.omnime.app.api.e2e;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.jaeychoi.omnime.domain.assistant.AgentMessage;
import com.jaeychoi.omnime.domain.assistant.AgentModel;
import com.jaeychoi.omnime.domain.assistant.AgentModelReply;
import com.jaeychoi.omnime.domain.assistant.tool.ToolCall;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.Decision;
import com.jaeychoi.omnime.domain.interpretation.ai.decision.DecisionGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.usage.AiUsage;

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
     * 대역이 실제로 몇 번 불렸는지 센다.
     *
     * <p><b>이 수가 표본 수와 같아야 실측이 성립한다.</b> 대역을 거치지 않고 끝난 표본이 있으면 그 표본은
     * 지연을 물지 않아 밀리초에 끝난다 — 그러면 재고 있는 것이 전달 경로가 아니다.
     */
    static final AtomicInteger CALLS = new AtomicInteger();

    /**
     * 에이전트 모델 대역. 앞문({@link #benchDecisionGateway()})이 일정 에이전트로 곧장 보내므로 한 표본에 두 번 불린다 — 처음에
     * 지연을 물고 새 일정 하나(확신 0.95)를 {@code propose_creates}로 내밀고, 도구 결과가 돌아오면 말로 끝낸다. 지연과 셈은 처음
     * 한 번에만 건다(한 표본 = 한 번).
     */
    @Bean
    @Primary
    AgentModel benchAgentModel() {
        ObjectMapper json = new ObjectMapper();
        return request -> {
            if (request.messages().getLast().role() == AgentMessage.Role.TOOL) {
                return AgentModelReply.answer("실측용 회의를 제안했어요.");
            }
            CALLS.incrementAndGet();
            sleep();
            ObjectNode arguments = json.createObjectNode();
            arguments
                    .putArray("items")
                    .addObject()
                    .put("title", "실측용 회의")
                    .put("start", "2026-11-12T15:00")
                    .put("end", "2026-11-12T16:00")
                    .put("location", "회의실 A")
                    .put("confidence", 95);
            return AgentModelReply.calls(new ToolCall(UUID.randomUUID().toString(), "propose_creates", arguments));
        };
    }

    /** 앞문(Jev) 대역 — 늘 "추가"라고 확신해 일정 에이전트로 곧장 보낸다. 밖으로 나가지 않게, 그리고 갈래가 하나로 고정되게. */
    @Bean
    @Primary
    DecisionGateway benchDecisionGateway() {
        return request -> new Decision(
                Map.of(
                        "action", new Decision.Answer("CREATE", 0.95, null),
                        "mixed", new Decision.Answer(null, 0, 0.0)),
                "bench-stub",
                AiUsage.unreported());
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
