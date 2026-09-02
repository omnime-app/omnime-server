package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.URI;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.junit.jupiter.api.Test;

/**
 * 같은 문장을 두 번 묻지 않는다.
 *
 * <p>노리는 것은 <b>한 대화방의 형제 잡들</b>이다. 방 하나에 우리 사용자가 셋이면 같은 메시지로 잡이
 * 셋 생기는데, 그것은 맞는 동작이다 — 사용자마다 자기 일정으로 해석되어야 한다. 틀린 것은 그 셋이
 * 같은 답을 세 번 사 오는 것뿐이다.
 */
class CachingAiGatewayTest {

    private static final String PROMPT = "system prompt";
    private static final String TEXT = "내일 3시 회의합시다";

    private final CountingGateway provider = new CountingGateway();
    private final InMemoryCache cache = new InMemoryCache();
    private final CachingAiGateway gateway = new CachingAiGateway(provider, cache);

    @Test
    void asksTheModelOnlyOnceForTheSameMessage() {
        AiResponse first = gateway.generate(request(PROMPT, TEXT));
        AiResponse second = gateway.generate(request(PROMPT, TEXT));

        assertThat(provider.calls).as("사람 수만큼이 아니라 한 번만 부른다").hasSize(1);
        assertThat(second).isEqualTo(first);
    }

    /**
     * 어느 모델이 답했는지가 제안과 함께 남아야 한다. 폴백이 다른 모델로 답했을 수 있고, 캐시에서
     * 꺼낸 답이 그 사실을 잃으면 잘못 읽힌 해석을 열어 봐도 어느 모델의 답인지 알 수 없다.
     */
    @Test
    void keepsWhichModelAnswered() {
        gateway.generate(request(PROMPT, TEXT));

        assertThat(gateway.generate(request(PROMPT, TEXT)).model()).isEqualTo("some-model");
    }

    /** 지시문에는 사용자의 시간대에서 만든 기준 시각이 들어 있다. 그것이 다르면 답도 달라야 한다. */
    @Test
    void doesNotShareAnAnswerAcrossDifferentPrompts() {
        gateway.generate(request(PROMPT, TEXT));
        gateway.generate(request(PROMPT + " (Asia/Tokyo)", TEXT));

        assertThat(provider.calls).hasSize(2);
    }

    @Test
    void doesNotShareAnAnswerAcrossDifferentInputs() {
        gateway.generate(request(PROMPT, TEXT));
        gateway.generate(request(PROMPT, "내일 4시 회의합시다"));

        assertThat(provider.calls).hasSize(2);
    }

    /**
     * <b>이어 붙이기 전에 길이를 넣는 이유가 이것이다.</b> 구분자만 두면 지시문의 꼬리와 입력의 머리를
     * 옮긴 서로 다른 두 쌍이 같은 바이트열로 합쳐져, 한쪽의 답이 다른 쪽에 나간다.
     */
    @Test
    void doesNotConfuseAPromptAndInputSplitDifferently() {
        gateway.generate(request("ab", "c"));
        gateway.generate(request("a", "bc"));

        assertThat(provider.calls).as("경계를 옮긴 두 쌍은 서로 다른 요청이다").hasSize(2);
    }

    /**
     * 그림 주소는 만료되는 presigned URL이라 같은 사진도 발급할 때마다 달라진다. 캐시에 넣어 봐야
     * 맞을 일이 없고, 사진은 사용자가 각자 올린 것이라 나눠 쓸 것도 아니다.
     */
    @Test
    void doesNotCacheRequestsThatCarryImages() {
        AiRequest withImage = new AiRequest(PROMPT, TEXT, List.of(URI.create("https://signed.example/a.jpg")));

        gateway.generate(withImage);
        gateway.generate(withImage);

        assertThat(provider.calls).hasSize(2);
        assertThat(cache.stored).isEmpty();
    }

    /** 캐시는 비용을 아끼는 장치이지 해석의 전제가 아니다. 죽으면 예전처럼 동작할 뿐이어야 한다. */
    @Test
    void keepsWorkingWhenTheCacheIsDead() {
        CachingAiGateway overADeadCache = new CachingAiGateway(provider, new DeadCache());

        assertThat(overADeadCache.generate(request(PROMPT, TEXT)).content()).isEqualTo("answer 1");
        assertThat(overADeadCache.generate(request(PROMPT, TEXT)).content()).isEqualTo("answer 2");
    }

    private static AiRequest request(String systemPrompt, String text) {
        return new AiRequest(systemPrompt, text, List.of());
    }

    private static final class CountingGateway implements AiGateway {

        private final List<AiRequest> calls = new ArrayList<>();

        @Override
        public AiResponse generate(AiRequest request) {
            calls.add(request);
            return new AiResponse("answer " + calls.size(), "some-model");
        }
    }

    private static final class InMemoryCache implements InterpretationResponseCache {

        private final Map<String, AiResponse> stored = new HashMap<>();

        @Override
        public Optional<AiResponse> find(String key) {
            return Optional.ofNullable(stored.get(key));
        }

        @Override
        public void put(String key, AiResponse response) {
            stored.putIfAbsent(key, response);
        }
    }

    /** 못 찾은 것처럼 굴고 쓰기는 삼킨다 — 실제 어댑터가 Redis가 죽었을 때 하는 일과 같다. */
    private static final class DeadCache implements InterpretationResponseCache {

        @Override
        public Optional<AiResponse> find(String key) {
            return Optional.empty();
        }

        @Override
        public void put(String key, AiResponse response) {
            // 삼킨다.
        }
    }
}
