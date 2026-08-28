package com.jaeychoi.omnime.domain.policy;

import java.time.Instant;
import java.util.UUID;

/** 정책 문서의 한 버전. 같은 {@link PolicyType}에 여러 버전이 쌓인다. */
public record Policy(
        UUID id, PolicyType type, String version, String content, Instant effectiveAt, Instant createdAt) {}
