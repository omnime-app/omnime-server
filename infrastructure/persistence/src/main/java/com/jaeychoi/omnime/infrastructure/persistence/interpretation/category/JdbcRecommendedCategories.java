package com.jaeychoi.omnime.infrastructure.persistence.interpretation.category;

import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;

import com.jaeychoi.omnime.domain.interpretation.proposal.category.RecommendedCategories;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

/** 제안마다 적어 둔 추천 종류. 처음 적은 줄이 남는다 — 같은 제안을 두 번 적으면 뒤의 것은 버린다. */
@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JdbcRecommendedCategories implements RecommendedCategories {

    private final NamedParameterJdbcTemplate jdbc;

    @Override
    public void save(UUID proposalId, UUID categoryId, double confidence, String promptVersion, Instant at) {
        jdbc.update(
                """
                INSERT INTO proposal_category_recommendations
                       (interpretation_id, category_id, confidence, prompt_version, recommended_at)
                VALUES (:proposalId, :categoryId, :confidence, :promptVersion, :at)
                ON CONFLICT (interpretation_id) DO NOTHING
                """,
                new MapSqlParameterSource("proposalId", proposalId)
                        .addValue("categoryId", categoryId)
                        .addValue("confidence", confidence)
                        .addValue("promptVersion", promptVersion)
                        .addValue("at", at.atOffset(ZoneOffset.UTC)));
    }

    @Override
    public Map<UUID, UUID> categoryIdsOf(Collection<UUID> proposalIds) {
        Map<UUID, UUID> found = new HashMap<>();
        if (proposalIds.isEmpty()) {
            return found;
        }
        jdbc.query(
                """
                SELECT interpretation_id, category_id FROM proposal_category_recommendations
                 WHERE interpretation_id IN (:ids) AND category_id IS NOT NULL
                """,
                new MapSqlParameterSource("ids", proposalIds),
                rs -> {
                    found.put(rs.getObject("interpretation_id", UUID.class), rs.getObject("category_id", UUID.class));
                });
        return found;
    }
}
