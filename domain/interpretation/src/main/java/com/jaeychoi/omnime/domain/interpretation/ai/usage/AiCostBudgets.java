package com.jaeychoi.omnime.domain.interpretation.ai.usage;

import java.util.UUID;

/** 사람마다의 한 달 AI 비용 예산. 요금제가 정하므로 사람마다 다르다. */
@FunctionalInterface
public interface AiCostBudgets {

    AiCostBudget of(UUID userId);

    static AiCostBudgets unlimited() {
        return userId -> AiCostBudget.unlimited();
    }
}
