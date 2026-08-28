package com.jaeychoi.omnime.domain.policy;

import java.time.Instant;
import java.util.Comparator;

/** 현재 시행 중인 정책 문서를 조회한다. 시행 시각이 미래인 버전은 후보에서 뺀다. */
public class GetCurrentPolicy {

    private final PolicyRepository policies;

    public GetCurrentPolicy(PolicyRepository policies) {
        this.policies = policies;
    }

    public Policy current(PolicyType type) {
        Instant now = Instant.now();

        return policies.findByType(type).stream()
                .filter(policy -> !policy.effectiveAt().isAfter(now))
                .max(Comparator.comparing(Policy::effectiveAt))
                .orElseThrow(() -> new PolicyNotFoundException("No policy is currently effective for type: " + type));
    }
}
