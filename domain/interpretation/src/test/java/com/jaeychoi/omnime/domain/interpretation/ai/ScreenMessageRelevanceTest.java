package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 벡터는 2차원으로 세운다. 코사인은 차원 수를 가리지 않고, 두 축을 일정과 잡담에 하나씩 주면 점수가
 * 손으로 계산되는 값이 되어 임계값이 무엇을 가르는지가 테스트에 그대로 드러난다.
 *
 * <p>일정 축 (1,0), 잡담 축 (0,1). 일정 쪽 메시지의 점수는 1 − 0 = 1, 잡담 쪽은 0 − 1 = −1이고,
 * 두 축의 한가운데는 0.707 − 0.707 = 0이다.
 */
class ScreenMessageRelevanceTest {

    private static final List<Float> SCHEDULE_AXIS = List.of(1f, 0f);
    private static final List<Float> CHITCHAT_AXIS = List.of(0f, 1f);
    private static final List<Float> BETWEEN = List.of(1f, 1f);

    private static final float KEEP_THRESHOLD = -0.5f;
    private static final float INTERPRET_THRESHOLD = 0.5f;

    @Test
    void keepsAndInterpretsAMessageThatSitsOnTheScheduleSide() {
        RelevanceVerdict verdict = screener(anchors()).judge(SCHEDULE_AXIS);

        assertThat(verdict.score()).isEqualTo(1f);
        assertThat(verdict.worthKeeping()).isTrue();
        assertThat(verdict.worthInterpreting()).isTrue();
    }

    @Test
    void keepsNeitherWhenTheMessageSitsOnTheChitchatSide() {
        RelevanceVerdict verdict = screener(anchors()).judge(CHITCHAT_AXIS);

        assertThat(verdict.score()).isEqualTo(-1f);
        assertThat(verdict.worthKeeping()).isFalse();
        assertThat(verdict.worthInterpreting()).isFalse();
    }

    /** 두 임계값을 나눈 이유가 이 자리다. 애매한 메시지는 남기되 AI로는 보내지 않는다. */
    @Test
    void keepsButDoesNotInterpretAMessageBetweenTheTwo() {
        RelevanceVerdict verdict = screener(anchors()).judge(BETWEEN);

        assertThat(verdict.score()).isEqualTo(0f);
        assertThat(verdict.worthKeeping()).isTrue();
        assertThat(verdict.worthInterpreting()).isFalse();
    }

    @Test
    void passesWhenTheMessageHasNoVector() {
        RelevanceVerdict verdict = screener(anchors()).judge(List.of());

        assertThat(verdict.worthKeeping()).isTrue();
        assertThat(verdict.worthInterpreting()).isTrue();
        assertThat(Float.isNaN(verdict.score())).isTrue();
    }

    /** 기준이 없는데 거르는 것이 가장 나쁘다. 한쪽 본이 통째로 빠지면 점수의 뜻이 달라진다. */
    @Test
    void passesWhenOneSideOfTheAnchorsIsMissing() {
        List<RelevanceAnchor> scheduleOnly = List.of(anchor(RelevanceAnchorKind.SCHEDULE, "내일 3시 회의", SCHEDULE_AXIS));

        RelevanceVerdict verdict = screener(scheduleOnly).judge(CHITCHAT_AXIS);

        assertThat(verdict.worthKeeping()).isTrue();
        assertThat(verdict.worthInterpreting()).isTrue();
    }

    @Test
    void passesWhenTheEmbeddingProviderIsDown() {
        StubEmbeddings embeddings = new StubEmbeddings();
        embeddings.failure = new IllegalStateException("provider is down");

        InboundScreening screened = new ScreenMessageRelevance(
                        new StubAnchors(anchors()),
                        embeddings,
                        KEEP_THRESHOLD,
                        INTERPRET_THRESHOLD,
                        Duration.ofMinutes(5),
                        Clock.systemUTC())
                .screen("내일 3시에 회의합시다");

        assertThat(screened.worthKeeping()).isTrue();
        assertThat(screened.embedding()).isEmpty();
        assertThat(screened.model()).isNull();
    }

    /** 마이그레이션은 외부 호출을 할 수 없어 문장만 넣는다. 벡터를 채우는 것은 이쪽 몫이다. */
    @Test
    void fillsAndStoresAnchorsThatHaveNoVectorYet() {
        List<RelevanceAnchor> unfilled = List.of(
                anchor(RelevanceAnchorKind.SCHEDULE, "내일 3시 회의", List.of()),
                anchor(RelevanceAnchorKind.CHITCHAT, "ㅋㅋㅋ", List.of()));
        StubAnchors anchors = new StubAnchors(unfilled);
        StubEmbeddings embeddings = new StubEmbeddings();
        embeddings.byText.put("내일 3시 회의", SCHEDULE_AXIS);
        embeddings.byText.put("ㅋㅋㅋ", CHITCHAT_AXIS);

        RelevanceVerdict verdict = screener(anchors, embeddings).judge(SCHEDULE_AXIS);

        assertThat(verdict.score()).isEqualTo(1f);
        assertThat(anchors.saved).hasSize(2);
        assertThat(anchors.saved.values()).allSatisfy(model -> assertThat(model).isEqualTo(embeddings.model()));
    }

    /** 모델이 바뀌면 좌표계가 통째로 달라진다. 이전 모델로 뜬 벡터는 다시 떠야 한다. */
    @Test
    void refillsAnchorsThatWereEmbeddedWithAnotherModel() {
        List<RelevanceAnchor> stale = List.of(
                new RelevanceAnchor(
                        UUID.randomUUID(), RelevanceAnchorKind.SCHEDULE, "내일 3시 회의", SCHEDULE_AXIS, "old-model"),
                new RelevanceAnchor(
                        UUID.randomUUID(), RelevanceAnchorKind.CHITCHAT, "ㅋㅋㅋ", CHITCHAT_AXIS, "old-model"));
        StubAnchors anchors = new StubAnchors(stale);
        StubEmbeddings embeddings = new StubEmbeddings();
        embeddings.byText.put("내일 3시 회의", SCHEDULE_AXIS);
        embeddings.byText.put("ㅋㅋㅋ", CHITCHAT_AXIS);

        screener(anchors, embeddings).judge(SCHEDULE_AXIS);

        assertThat(anchors.saved).hasSize(2);
    }

    /** 문장을 고치는 것이 배포가 아니라 INSERT 한 줄이려면, 서버가 다시 뜨지 않아도 반영돼야 한다. */
    @Test
    void rereadsAnchorsOnceTheRefreshIntervalHasPassed() {
        StubAnchors anchors = new StubAnchors(anchors());
        MutableClock clock = new MutableClock(Instant.parse("2026-09-01T00:00:00Z"));
        ScreenMessageRelevance screener = new ScreenMessageRelevance(
                anchors, new StubEmbeddings(), KEEP_THRESHOLD, INTERPRET_THRESHOLD, Duration.ofMinutes(5), clock);

        screener.judge(SCHEDULE_AXIS);
        screener.judge(SCHEDULE_AXIS);
        assertThat(anchors.reads).isEqualTo(1);

        clock.now = clock.now.plus(Duration.ofMinutes(6));
        screener.judge(SCHEDULE_AXIS);
        assertThat(anchors.reads).isEqualTo(2);
    }

    /** 앵커를 못 읽었다고 판정을 멈추면 그 사이의 메시지가 전부 통과해 버린다. */
    @Test
    void keepsUsingTheCachedAnchorsWhenTheRepositoryFails() {
        StubAnchors anchors = new StubAnchors(anchors());
        MutableClock clock = new MutableClock(Instant.parse("2026-09-01T00:00:00Z"));
        ScreenMessageRelevance screener = new ScreenMessageRelevance(
                anchors, new StubEmbeddings(), KEEP_THRESHOLD, INTERPRET_THRESHOLD, Duration.ofMinutes(5), clock);
        screener.judge(SCHEDULE_AXIS);

        anchors.failure = new IllegalStateException("database is down");
        clock.now = clock.now.plus(Duration.ofMinutes(6));

        assertThat(screener.judge(CHITCHAT_AXIS).worthKeeping()).isFalse();
    }

    private static ScreenMessageRelevance screener(List<RelevanceAnchor> anchors) {
        return screener(new StubAnchors(anchors), new StubEmbeddings());
    }

    private static ScreenMessageRelevance screener(StubAnchors anchors, StubEmbeddings embeddings) {
        return new ScreenMessageRelevance(
                anchors, embeddings, KEEP_THRESHOLD, INTERPRET_THRESHOLD, Duration.ofMinutes(5), Clock.systemUTC());
    }

    private static List<RelevanceAnchor> anchors() {
        return List.of(
                anchor(RelevanceAnchorKind.SCHEDULE, "내일 3시 회의", SCHEDULE_AXIS),
                anchor(RelevanceAnchorKind.CHITCHAT, "ㅋㅋㅋ", CHITCHAT_AXIS));
    }

    private static RelevanceAnchor anchor(RelevanceAnchorKind kind, String text, List<Float> embedding) {
        return new RelevanceAnchor(
                UUID.randomUUID(), kind, text, embedding, embedding.isEmpty() ? null : StubEmbeddings.MODEL);
    }

    private static final class StubAnchors implements RelevanceAnchorRepository {

        private final List<RelevanceAnchor> anchors;
        private final Map<UUID, String> saved = new HashMap<>();
        private int reads;
        private RuntimeException failure;

        private StubAnchors(List<RelevanceAnchor> anchors) {
            this.anchors = new ArrayList<>(anchors);
        }

        @Override
        public List<RelevanceAnchor> findActive() {
            if (failure != null) {
                throw failure;
            }
            reads++;
            return List.copyOf(anchors);
        }

        @Override
        public void saveEmbedding(UUID anchorId, List<Float> embedding, String model) {
            saved.put(anchorId, model);
        }
    }

    private static final class StubEmbeddings implements EmbeddingGateway {

        private static final String MODEL = "stub-embedding";

        private final Map<String, List<Float>> byText = new HashMap<>();
        private RuntimeException failure;

        @Override
        public String model() {
            return MODEL;
        }

        @Override
        public List<Float> embed(String text) {
            if (failure != null) {
                throw failure;
            }
            return byText.getOrDefault(text, SCHEDULE_AXIS);
        }

        @Override
        public List<List<Float>> embedAll(List<String> texts) {
            if (failure != null) {
                throw failure;
            }
            return texts.stream()
                    .map(text -> byText.getOrDefault(text, SCHEDULE_AXIS))
                    .toList();
        }
    }

    private static final class MutableClock extends Clock {

        private Instant now;

        private MutableClock(Instant now) {
            this.now = now;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
