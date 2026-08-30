package com.jaeychoi.omnime.infrastructure.persistence.policy;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import com.jaeychoi.omnime.domain.policy.PolicyRepository;

/** {@code domain:policy}가 선언한 포트의 JPA 어댑터를 배선한다. */
@Configuration
class PolicyPersistenceConfiguration {

    @Bean
    PolicyRepository policyRepository(PolicyJpaRepository policies) {
        return new JpaPolicyRepository(policies);
    }
}
