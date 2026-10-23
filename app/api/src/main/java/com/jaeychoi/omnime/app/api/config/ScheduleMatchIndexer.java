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

    /** 한 건씩 뜨기가 이만큼 내리 실패하고 하나도 못 떴으면 임베딩이 안 되는 것으로 본다. */
    static final int GIVE_UP_AFTER = 3;

    /** 묶음 저장 뒤 한 번에 뜨는 수. 채우기 작업의 기본 덩어리({@code backfill-batch-size})와 같다. */
    static final int CHANGED_CHUNK = 100;

    /** 채우기가 다음에 이어 읽을 자리. 비어 있으면 처음부터다. 실행 사이에도 남는다(프로세스 안에서만). */
    private UUID resumeAfter;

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
     * 묶음 저장(캘린더 동기화)의 커밋 뒤. 한 작업으로 받아 {@link #CHANGED_CHUNK}개씩 모델에 한 번에 넣는다 — 일정마다 작업을 하나씩
     * 걸면 200개가 대기열을 채우고 모델을 200번 돌린다. 덩어리 하나가 실패해도 나머지는 뜨고, 빈 자리는 채우기 작업이 줍는다.
     */
    @Override
    public void changedAll(UUID userId, Collection<UUID> scheduleIds) {
        List<UUID> ids = List.copyOf(scheduleIds);
        try {
            afterSave.execute(() -> {
                for (int from = 0; from < ids.size(); from += CHANGED_CHUNK) {
                    List<UUID> chunk = ids.subList(from, Math.min(from + CHANGED_CHUNK, ids.size()));
                    try {
                        index(userId, chunk);
                    } catch (RuntimeException failed) {
                        log.warn("{} schedule match vectors not indexed: {}", chunk.size(), failed.toString());
                    }
                }
            });
        } catch (RuntimeException rejected) {
            log.debug("{} schedule match vectors deferred to backfill: {}", ids.size(), rejected.toString());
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
     *
     * <p><b>못 뜨는 행이 앞을 영영 막지 않게 한다.</b> 덩어리 하나가 실패하면 한 건씩 다시 떠서 되는 것만 채우고 안 되는
     * 행은 건너뛴다. 이어 읽을 자리({@link #resumeAfter})는 실행과 실행 사이에도 남아, 다음 실행은 지난번이 멈춘 뒤부터
     * 읽고 끝에 닿으면 처음으로 돌아간다 — 건너뛴 행은 한 바퀴 뒤에 다시 시도된다.
     *
     * <p>한 건씩 뜨기가 {@link #GIVE_UP_AFTER}번 내리 실패하고 그 덩어리에서 하나도 못 떴으면 임베딩 자체가 안 되는
     * 것으로 보고 이번 실행을 멈춘다(모델을 못 받는 동안 행마다 받기를 되풀이하지 않게). 그때도 자리는 실패한 행
     * 뒤로 옮겨 둔다.
     */
    @Override
    public synchronized int fillMissing(int batchSize, int maxBatches) {
        String model = embeddings.model();
        UUID after = resumeAfter;
        int filled = 0;
        for (int batch = 0; batch < maxBatches; batch++) {
            List<ScheduleMatchText> texts = vectors.findMissing(model, after, batchSize);
            if (texts.isEmpty()) {
                after = null;
                break;
            }
            Batch done = fillBatch(texts);
            filled += done.filled();
            after = done.lastTried();
            if (done.gaveUp()) {
                break;
            }
            if (texts.size() < batchSize) {
                after = null;
                break;
            }
        }
        resumeAfter = after;
        return filled;
    }

    /** 덩어리째 뜨고, 실패하면 한 건씩. */
    private Batch fillBatch(List<ScheduleMatchText> texts) {
        try {
            return new Batch(embedAndStore(texts).size(), texts.getLast().scheduleId(), false);
        } catch (RuntimeException failed) {
            log.warn("schedule match vector batch failed, retrying one by one: {}", failed.toString());
        }
        int filled = 0;
        int failuresInARow = 0;
        UUID lastTried = null;
        for (ScheduleMatchText text : texts) {
            lastTried = text.scheduleId();
            try {
                filled += embedAndStore(List.of(text)).size();
                failuresInARow = 0;
            } catch (RuntimeException failed) {
                failuresInARow++;
                log.warn("schedule {} match vector skipped this round: {}", text.scheduleId(), failed.toString());
                if (filled == 0 && failuresInARow >= GIVE_UP_AFTER) {
                    return new Batch(0, lastTried, true);
                }
            }
        }
        return new Batch(filled, lastTried, false);
    }

    /** 덩어리 하나의 결과. {@code lastTried}가 다음에 이어 읽을 자리다. */
    private record Batch(int filled, UUID lastTried, boolean gaveUp) {}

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
