package com.jaeychoi.omnime.domain.admin.metrics;

/** 모델·프롬프트 버전 조합 하나의 성적. 버전을 올렸을 때 무엇이 좋아졌는지 이 표로만 말할 수 있다. */
public record ModelOutcome(String model, String promptVersion, long total, double averageConfidence) {}
