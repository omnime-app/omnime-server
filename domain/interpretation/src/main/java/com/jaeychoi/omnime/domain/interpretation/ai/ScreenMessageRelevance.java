package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import lombok.extern.slf4j.Slf4j;

/**
 * 메시지가 일정 얘기인지 가른다. 기준은 {@link RelevanceAnchor}이고 값은 테이블에 있다.
 *
 * <p>비교는 코사인 유사도다. 일정 앵커 중 가장 닮은 것에서 잡담 앵커 중 가장 닮은 것을 빼 점수를
 * 낸다. 한쪽만 보면 임계값이 서지 않는다 — "회의 재밌었어요"는 일정 문장과도 꽤 닮아 있다.
 *
 * <p>앵커는 메모리에 이고 주기적으로 다시 읽는다. 문장을 고치거나 더하는 것은 배포가 아니라 INSERT
 * 한 줄이어야 하고, 그러려면 서버가 다시 뜨지 않아도 반영돼야 한다.
 *
 * <p>벡터가 비어 있는 앵커는 여기서 채운다. 마이그레이션은 외부 호출을 할 수 없어 문장만 넣는다.
 */
@Slf4j
public class ScreenMessageRelevance {

    private final RelevanceAnchorRepository anchors;
    private final EmbeddingGateway embeddings;
    private final float keepThreshold;
    private final float interpretThreshold;
    private final Duration refreshInterval;
    private final Clock clock;

    private volatile List<RelevanceAnchor> cached = List.of();
    private volatile Instant refreshedAt = Instant.MIN;

    public ScreenMessageRelevance(
            RelevanceAnchorRepository anchors,
            EmbeddingGateway embeddings,
            float keepThreshold,
            float interpretThreshold,
            Duration refreshInterval,
            Clock clock) {
        this.anchors = anchors;
        this.embeddings = embeddings;
        this.keepThreshold = keepThreshold;
        this.interpretThreshold = interpretThreshold;
        this.refreshInterval = refreshInterval;
        this.clock = clock;
    }

    /** 수신 시점. 벡터를 뜨고 그 자리에서 남길 값어치가 있는지까지 본다. */
    public InboundScreening screen(String text) {
        if (text == null || text.isBlank()) {
            return InboundScreening.undecidable();
        }
        List<Float> embedding;
        try {
            embedding = embeddings.embed(text);
        } catch (RuntimeException unavailable) {
            // 임베딩이 죽었다고 메시지를 버리지 않는다. 벡터 없이 들어온 메시지는 워커가 통과로 읽는다.
            log.warn("relevance screening skipped, embedding unavailable: {}", unavailable.toString());
            return InboundScreening.undecidable();
        }
        return new InboundScreening(embedding, embeddings.model(), judge(embedding));
    }

    /** 해석 직전. 벡터는 수신 때 떠 둔 것을 그대로 쓴다. */
    public RelevanceVerdict judge(List<Float> embedding) {
        if (embedding == null || embedding.isEmpty()) {
            return RelevanceVerdict.undecidable();
        }
        Map<RelevanceAnchorKind, List<RelevanceAnchor>> byKind = usable();
        List<RelevanceAnchor> schedule = byKind.getOrDefault(RelevanceAnchorKind.SCHEDULE, List.of());
        List<RelevanceAnchor> chitchat = byKind.getOrDefault(RelevanceAnchorKind.CHITCHAT, List.of());
        // 한쪽이 비면 점수가 한쪽 유사도 그대로가 되어 임계값의 뜻이 달라진다. 그럴 바에는 판정하지
        // 않는다 — 기준이 없는데 거르는 것이 가장 나쁘다.
        if (schedule.isEmpty() || chitchat.isEmpty()) {
            return RelevanceVerdict.undecidable();
        }

        float score = maxSimilarity(embedding, schedule) - maxSimilarity(embedding, chitchat);
        return new RelevanceVerdict(score >= keepThreshold, score >= interpretThreshold, score);
    }

    private Map<RelevanceAnchorKind, List<RelevanceAnchor>> usable() {
        return anchorsNow().stream()
                .filter(anchor -> anchor.isEmbeddedWith(embeddings.model()))
                .collect(Collectors.groupingBy(RelevanceAnchor::kind));
    }

    private List<RelevanceAnchor> anchorsNow() {
        Instant now = clock.instant();
        if (now.isBefore(refreshedAt.plus(refreshInterval))) {
            return cached;
        }
        // 실패하면 이고 있던 것을 그대로 쓴다. 앵커를 못 읽었다고 판정을 멈추면 그 사이의 메시지가
        // 전부 통과해 버린다.
        try {
            cached = fill(anchors.findActive());
            refreshedAt = now;
        } catch (RuntimeException unavailable) {
            log.warn("relevance anchors could not be refreshed: {}", unavailable.toString());
        }
        return cached;
    }

    /** 벡터가 없거나 다른 모델로 뜬 앵커를 채운다. 채운 값은 저장해 다음 기동에서 다시 부르지 않는다. */
    private List<RelevanceAnchor> fill(List<RelevanceAnchor> found) {
        String model = embeddings.model();
        List<RelevanceAnchor> stale =
                found.stream().filter(anchor -> !anchor.isEmbeddedWith(model)).toList();
        if (stale.isEmpty()) {
            return found;
        }

        List<List<Float>> vectors =
                embeddings.embedAll(stale.stream().map(RelevanceAnchor::text).toList());
        if (vectors.size() != stale.size()) {
            throw new IllegalStateException(
                    "embedding gateway returned " + vectors.size() + " vectors for " + stale.size() + " anchors");
        }

        List<RelevanceAnchor> filled = new ArrayList<>(found);
        for (int i = 0; i < stale.size(); i++) {
            RelevanceAnchor anchor = stale.get(i);
            List<Float> vector = vectors.get(i);
            anchors.saveEmbedding(anchor.id(), vector, model);
            filled.set(
                    filled.indexOf(anchor),
                    new RelevanceAnchor(anchor.id(), anchor.kind(), anchor.text(), vector, model));
        }
        log.info("filled {} relevance anchor embeddings with {}", stale.size(), model);
        return List.copyOf(filled);
    }

    private static float maxSimilarity(List<Float> embedding, List<RelevanceAnchor> against) {
        float best = -1f;
        for (RelevanceAnchor anchor : against) {
            best = Math.max(best, cosine(embedding, anchor.embedding()));
        }
        return best;
    }

    /**
     * 길이가 다르면 비교하지 않는다. 모델이 바뀌어 차원이 달라진 벡터가 섞였다는 뜻이고, 앞쪽만 잘라
     * 재면 뜻 없는 수가 나온다.
     */
    private static float cosine(List<Float> left, List<Float> right) {
        if (left.size() != right.size() || left.isEmpty()) {
            return -1f;
        }
        double dot = 0;
        double leftNorm = 0;
        double rightNorm = 0;
        for (int i = 0; i < left.size(); i++) {
            double l = left.get(i);
            double r = right.get(i);
            dot += l * r;
            leftNorm += l * l;
            rightNorm += r * r;
        }
        if (leftNorm == 0 || rightNorm == 0) {
            return -1f;
        }
        return (float) (dot / (Math.sqrt(leftNorm) * Math.sqrt(rightNorm)));
    }
}
