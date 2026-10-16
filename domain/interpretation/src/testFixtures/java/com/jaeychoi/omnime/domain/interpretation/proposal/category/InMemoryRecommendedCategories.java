package com.jaeychoi.omnime.domain.interpretation.proposal.category;

import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** 적어 둔 추천 종류를 메모리에. 처음 적은 줄이 남는다(JDBC와 같다). */
public final class InMemoryRecommendedCategories implements RecommendedCategories {

    private final Map<UUID, Row> rows = new ConcurrentHashMap<>();

    @Override
    public void save(UUID proposalId, UUID categoryId, double confidence, String promptVersion, Instant at) {
        rows.putIfAbsent(proposalId, new Row(categoryId, confidence, promptVersion));
    }

    @Override
    public Map<UUID, UUID> categoryIdsOf(Collection<UUID> proposalIds) {
        Map<UUID, UUID> found = new HashMap<>();
        proposalIds.forEach(id -> {
            Row row = rows.get(id);
            if (row != null && row.categoryId() != null) {
                found.put(id, row.categoryId());
            }
        });
        return found;
    }

    /** 그 종류가 지워졌다 — 저장소의 ON DELETE SET NULL과 같다. */
    public void categoryDeleted(UUID categoryId) {
        rows.replaceAll((id, row) ->
                categoryId.equals(row.categoryId()) ? new Row(null, row.confidence(), row.promptVersion()) : row);
    }

    public Map<UUID, Row> rows() {
        return Map.copyOf(rows);
    }

    /** @param categoryId 비어 있으면 물었지만 고르지 않았다 */
    public record Row(UUID categoryId, double confidence, String promptVersion) {}
}
