package com.jaeychoi.omnime.infrastructure.persistence.policy;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

import com.jaeychoi.omnime.domain.policy.PolicyType;

interface PolicyJpaRepository extends JpaRepository<PolicyEntity, UUID> {

    List<PolicyEntity> findByType(PolicyType type);
}
