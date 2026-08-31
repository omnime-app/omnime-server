package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.List;
import java.util.UUID;

public interface RelevanceAnchorRepository {

    /** 켜져 있는 기준 문장 전부. 꺼진 것은 지운 것이 아니라 왜 뺐는지를 남겨 둔 것이다. */
    List<RelevanceAnchor> findActive();

    void saveEmbedding(UUID anchorId, List<Float> embedding, String model);
}
