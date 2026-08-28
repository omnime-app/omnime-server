package com.jaeychoi.omnime.domain.policy;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

class ListPolicyVersionsTest {

    private final ListPolicyVersions listPolicyVersions = new ListPolicyVersions(type -> versionsOf(type));

    @Test
    void returnsVersionsNewestFirstWithoutContent() {
        List<PolicySummary> versions = listPolicyVersions.versions(PolicyType.TERMS_OF_SERVICE);

        assertThat(versions).extracting(PolicySummary::version).containsExactly("2.0", "1.0");
    }

    private static List<Policy> versionsOf(PolicyType type) {
        Instant now = Instant.now();
        return List.of(
                new Policy(
                        UUID.randomUUID(),
                        type,
                        "1.0",
                        "본문",
                        now.minus(30, ChronoUnit.DAYS),
                        now.minus(30, ChronoUnit.DAYS)),
                new Policy(
                        UUID.randomUUID(),
                        type,
                        "2.0",
                        "본문",
                        now.minus(1, ChronoUnit.DAYS),
                        now.minus(1, ChronoUnit.DAYS)));
    }
}
