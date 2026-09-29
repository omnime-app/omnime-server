package com.jaeychoi.omnime.domain.interpretation.ai.usage;

import java.time.Instant;

/** 사용량 한 줄 — 한 번 부른 것. */
public record AiUsageEntry(AiCaller caller, String model, AiUsage usage, Instant calledAt) {}
