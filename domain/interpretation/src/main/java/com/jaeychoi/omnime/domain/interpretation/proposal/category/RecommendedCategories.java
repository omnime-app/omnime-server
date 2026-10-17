package com.jaeychoi.omnime.domain.interpretation.proposal.category;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * 제안마다 적어 둔 추천 종류. 제안당 한 줄이고 다시 쓰지 않는다 — 처음 적은 것이 남는다. 그 종류가 지워지면 추천이 비고(다른 종류로 다시
 * 고르지 않는다), 제안이 지워지면 줄도 지워진다.
 */
public interface RecommendedCategories {

    /**
     * 처음 한 번만 적는다. 이미 있으면 그대로 둔다.
     *
     * @param categoryId 고른 종류. 맞는 것이 없다고 봤으면 {@code null}(그것도 "물어봤다"로 남는다)
     * @param confidence 고른 확신(0~1). 고르지 않고 하나뿐이라 정했으면 1
     * @param promptVersion 물은 질문 글의 판. 하나뿐이라 묻지 않았으면 {@code null}
     */
    void save(UUID proposalId, UUID categoryId, double confidence, String promptVersion, Instant at);

    /** 추천 종류가 있는 제안만, 제안 id → 종류 id. */
    Map<UUID, UUID> categoryIdsOf(Collection<UUID> proposalIds);
}
