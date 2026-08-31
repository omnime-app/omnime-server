package com.jaeychoi.omnime.infrastructure.persistence.interpretation;

import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchor;
import com.jaeychoi.omnime.domain.interpretation.ai.RelevanceAnchorRepository;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaRelevanceAnchorRepository implements RelevanceAnchorRepository {

    private final RelevanceAnchorJpaRepository anchors;

    @Override
    public List<RelevanceAnchor> findActive() {
        return anchors.findAllByActiveTrue().stream()
                .map(RelevanceAnchorEntity::toDomain)
                .toList();
    }

    @Override
    public void saveEmbedding(UUID anchorId, List<Float> embedding, String model) {
        float[] values = new float[embedding.size()];
        for (int i = 0; i < embedding.size(); i++) {
            values[i] = embedding.get(i);
        }
        anchors.updateEmbedding(anchorId, values, model);
    }
}
