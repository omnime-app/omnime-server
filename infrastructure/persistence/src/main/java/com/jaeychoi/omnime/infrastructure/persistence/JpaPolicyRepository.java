package com.jaeychoi.omnime.infrastructure.persistence;

import java.util.List;

import com.jaeychoi.omnime.domain.policy.Policy;
import com.jaeychoi.omnime.domain.policy.PolicyRepository;
import com.jaeychoi.omnime.domain.policy.PolicyType;

final class JpaPolicyRepository implements PolicyRepository {

    private final PolicyJpaRepository policies;

    JpaPolicyRepository(PolicyJpaRepository policies) {
        this.policies = policies;
    }

    @Override
    public List<Policy> findByType(PolicyType type) {
        return policies.findByType(type).stream().map(PolicyEntity::toDomain).toList();
    }
}
