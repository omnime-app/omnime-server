package com.jaeychoi.omnime.infrastructure.persistence.policy;

import java.util.List;

import com.jaeychoi.omnime.domain.policy.Policy;
import com.jaeychoi.omnime.domain.policy.PolicyRepository;
import com.jaeychoi.omnime.domain.policy.PolicyType;

import lombok.AccessLevel;
import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor(access = AccessLevel.PACKAGE)
final class JpaPolicyRepository implements PolicyRepository {

    private final PolicyJpaRepository policies;

    @Override
    public List<Policy> findByType(PolicyType type) {
        return policies.findByType(type).stream().map(PolicyEntity::toDomain).toList();
    }
}
