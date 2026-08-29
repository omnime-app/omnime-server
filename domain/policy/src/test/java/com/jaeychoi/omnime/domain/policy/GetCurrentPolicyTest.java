package com.jaeychoi.omnime.domain.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class GetCurrentPolicyTest {

    private final InMemoryPolicies policies = new InMemoryPolicies();
    private final GetCurrentPolicy getCurrentPolicy = new GetCurrentPolicy(policies);

    @Test
    void returnsTheMostRecentVersionThatIsAlreadyEffective() {
        Policy old = policyEffectiveAt("1.0", Instant.now().minus(30, ChronoUnit.DAYS));
        Policy current = policyEffectiveAt("2.0", Instant.now().minus(1, ChronoUnit.DAYS));
        policies.add(old);
        policies.add(current);

        assertThat(getCurrentPolicy.current(PolicyType.TERMS_OF_SERVICE)).isEqualTo(current);
    }

    @Test
    void excludesVersionsThatTakeEffectInTheFuture() {
        Policy current = policyEffectiveAt("1.0", Instant.now().minus(1, ChronoUnit.DAYS));
        Policy future = policyEffectiveAt("2.0", Instant.now().plus(30, ChronoUnit.DAYS));
        policies.add(current);
        policies.add(future);

        assertThat(getCurrentPolicy.current(PolicyType.TERMS_OF_SERVICE)).isEqualTo(current);
    }

    @Test
    void failsWhenNoVersionIsEffectiveYet() {
        policies.add(policyEffectiveAt("1.0", Instant.now().plus(1, ChronoUnit.DAYS)));

        assertThatThrownBy(() -> getCurrentPolicy.current(PolicyType.TERMS_OF_SERVICE))
                .isInstanceOf(PolicyNotFoundException.class);
    }

    @Test
    void findCurrentIsEmptyInsteadOfThrowingWhenNoVersionIsEffective() {
        policies.add(policyEffectiveAt("1.0", Instant.now().plus(1, ChronoUnit.DAYS)));

        assertThat(getCurrentPolicy.findCurrent(PolicyType.TERMS_OF_SERVICE)).isEmpty();
    }

    @Test
    void failsWhenNoVersionExistsAtAll() {
        assertThatThrownBy(() -> getCurrentPolicy.current(PolicyType.PRIVACY_POLICY))
                .isInstanceOf(PolicyNotFoundException.class);
    }

    private static Policy policyEffectiveAt(String version, Instant effectiveAt) {
        return new Policy(
                UUID.randomUUID(), PolicyType.TERMS_OF_SERVICE, version, "content", effectiveAt, Instant.now());
    }

    private static class InMemoryPolicies implements PolicyRepository {

        private final List<Policy> stored = new ArrayList<>();

        void add(Policy policy) {
            stored.add(policy);
        }

        @Override
        public List<Policy> findByType(PolicyType type) {
            return stored.stream().filter(policy -> policy.type() == type).toList();
        }
    }
}
