package com.jaeychoi.omnime.domain.admin.cost;

/** 지시문 판({@code ai_usage_records.prompt}) × 모델 하나의 부름 수와 비용(원). 비용이 큰 것부터. */
public record PromptModelCost(String prompt, String model, long calls, long costKrw) {}
