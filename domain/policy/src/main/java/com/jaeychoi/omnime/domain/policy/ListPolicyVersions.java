package com.jaeychoi.omnime.domain.policy;

import java.util.Comparator;
import java.util.List;

/** 정책 유형의 버전 목록을 최신순으로 조회한다. */
public class ListPolicyVersions {

    private final PolicyRepository policies;

    public ListPolicyVersions(PolicyRepository policies) {
        this.policies = policies;
    }

    public List<PolicySummary> versions(PolicyType type) {
        return policies.findByType(type).stream()
                .sorted(Comparator.comparing(Policy::effectiveAt).reversed())
                .map(PolicySummary::from)
                .toList();
    }
}
