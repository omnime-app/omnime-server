package com.jaeychoi.omnime.domain.policy;

import java.time.Instant;
import java.util.Comparator;
import java.util.Optional;

import lombok.RequiredArgsConstructor;

/** 현재 시행 중인 정책 문서를 조회한다. 시행 시각이 미래인 버전은 후보에서 뺀다. */
@RequiredArgsConstructor
public class GetCurrentPolicy {

    private final PolicyRepository policies;

    public Policy current(PolicyType type) {
        return findCurrent(type)
                .orElseThrow(() -> new PolicyNotFoundException("No policy is currently effective for type: " + type));
    }

    /**
     * 시행 중인 버전이 없어도 실패하지 않는 변형. 약관 동의 기록처럼 버전을 부가 정보로만 쓰는 호출자는
     * 문서가 아직 없다는 이유로 막히면 안 된다.
     */
    public Optional<Policy> findCurrent(PolicyType type) {
        Instant now = Instant.now();

        return policies.findByType(type).stream()
                .filter(policy -> !policy.effectiveAt().isAfter(now))
                .max(Comparator.comparing(Policy::effectiveAt));
    }
}
