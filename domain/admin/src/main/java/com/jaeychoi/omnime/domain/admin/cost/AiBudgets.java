package com.jaeychoi.omnime.domain.admin.cost;

import java.util.UUID;

/**
 * 사람마다의 한 달 AI 비용 예산(원). 요금제 설정({@code plans.*.monthly-ai-budget-krw})이 정하고, 누가 어느 요금제인지는
 * 결제 도메인이 안다 — 이 모듈은 둘 다 모르므로 {@code app:api}가 엮어 넘긴다.
 */
public interface AiBudgets {

    long monthlyBudgetKrw(UUID userId);

    /** 모든 요금제 가운데 가장 작은 예산. 예산에 닿았을 수 있는 사람만 골라 읽는 문턱이다. */
    long lowestMonthlyBudgetKrw();
}
