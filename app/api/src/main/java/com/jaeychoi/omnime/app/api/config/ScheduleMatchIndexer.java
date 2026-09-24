package com.jaeychoi.omnime.app.api.config;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;

import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingGateway;
import com.jaeychoi.omnime.domain.interpretation.ai.EmbeddingRole;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleMatchText;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleMatchVectors;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleTextChanges;

import lombok.extern.slf4j.Slf4j;

/**
 * 일정의 의미 벡터를 뜨고 잠가서 저장한다. {@code domain:schedule}(저장)과 {@code domain:interpretation}(임베딩)을
 * 함께 아는 곳이 {@code app:api}뿐이라 여기에 둔다.
 *
 * <p>뜨는 때는 셋이다.
 *
 * <ul>
 *   <li><b>일정을 만들거나 제목·설명을 고친 커밋 뒤</b>({@link #changed}). 저장소가 알린다. 요청 스레드를 붙잡지 않게
 *       따로 돈다 — 캘린더 동기화처럼 한 요청이 일정 수백 건을 저장하는 길이 있다.
 *   <li><b>대상을 찾다가 빈 것을 만났을 때</b>({@link #index}). 찾는 쪽이 몇 건까지만 그 자리에서 채운다.
 *   <li><b>채우기 작업</b>({@link #fillMissing}). 처음 들어온 일정 전부, 위의 둘이 놓친 것, 모델을 바꾼 뒤의 전부.
 * </ul>
 *
 * <p><b>뜨지 못해도 아무것도 실패시키지 않는다.</b> 벡터는 찾기를 돕는 덧붙임이고, 빈 자리는 채우기 작업이 다시 줍는다.
 */
@Slf4j
final class ScheduleMatchIndexer implements ScheduleTextChanges, ScheduleMatchBackfill {

    private final ScheduleMatchVectors vectors;
    private final EmbeddingGateway embeddings;
    /** 커밋 뒤 알림을 처리할 자리. 꽉 차면 버린다 — 채우기 작업이 줍는다. */
    private final Executor afterSave;

    ScheduleMatchIndexer(ScheduleMatchVectors vectors, EmbeddingGateway embeddings, Executor afterSave) {
        this.vectors = vectors;
        this.embeddings = embeddings;
        this.afterSave = afterSave;
    }

    @Override
    public void changed(UUID userId, UUID scheduleId) {
        try {
            afterSave.execute(() -> {
                try {
                    index(userId, List.of(scheduleId));
                } catch (RuntimeException failed) {
                    log.warn("schedule {} match vector not indexed: {}", scheduleId, failed.toString());
                }
            });
        } catch (RuntimeException rejected) {
            log.debug("schedule {} match vector deferred to backfill: {}", scheduleId, rejected.toString());
        }
    }

    /**
     * 이 사용자의 이 일정들을 지금 뜬다. 뜬 벡터를 돌려준다 — 저장이 버전에 밀려 버려졌어도 이번 요청에는 쓸 수 있다
     * (읽은 순간의 글로 뜬 것이다).
     */
    Map<UUID, float[]> index(UUID userId, Collection<UUID> scheduleIds) {
        if (scheduleIds.isEmpty()) {
            return Map.of();
        }
        return embedAndStore(vectors.textsOf(userId, scheduleIds));
    }

    /**
     * 벡터가 없는 일정을 {@code batchSize}건씩 최대 {@code maxBatches}번 채운다. 여러 번 돌려도 같다 — 채운 것은 다시
     * 걸리지 않는다. 채운 수를 돌려준다.
     */
    @Override
    public int fillMissing(int batchSize, int maxBatches) {
        String model = embeddings.model();
        UUID after = null;
        int filled = 0;
        for (int batch = 0; batch < maxBatches; batch++) {
            List<ScheduleMatchText> texts = vectors.findMissing(model, after, batchSize);
            if (texts.isEmpty()) {
                break;
            }
            filled += embedAndStore(texts).size();
            after = texts.getLast().scheduleId();
            if (texts.size() < batchSize) {
                break;
            }
        }
        return filled;
    }

    private Map<UUID, float[]> embedAndStore(List<ScheduleMatchText> texts) {
        if (texts.isEmpty()) {
            return Map.of();
        }
        String model = embeddings.model();
        List<List<Float>> embedded = embeddings.embedAll(
                texts.stream()
                        .map(text -> ScheduleTargetCandidate.matchableText(text.title(), text.description()))
                        .toList(),
                EmbeddingRole.PASSAGE);
        if (embedded.size() != texts.size()) {
            throw new IllegalStateException("embedding count mismatch: " + embedded.size() + " != " + texts.size());
        }
        Map<UUID, float[]> result = new LinkedHashMap<>();
        for (int i = 0; i < texts.size(); i++) {
            ScheduleMatchText text = texts.get(i);
            float[] vector = toArray(embedded.get(i));
            vectors.store(text.scheduleId(), text.version(), model, vector);
            result.put(text.scheduleId(), vector);
        }
        return result;
    }

    /** 커밋 뒤 뜨기를 멈춘다. 남은 것은 버린다 — 다음 기동의 채우기 작업이 줍는다. */
    void close() {
        if (afterSave instanceof ExecutorService service) {
            service.shutdownNow();
        }
    }

    private static float[] toArray(List<Float> vector) {
        float[] array = new float[vector.size()];
        for (int i = 0; i < array.length; i++) {
            array[i] = vector.get(i);
        }
        return array;
    }
}
