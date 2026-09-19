package com.jaeychoi.omnime.domain.billing.grant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.billing.purchase.Entitlement;

class GrantEntitlementTest {

    private static final Instant NOW = Instant.parse("2026-09-19T00:00:00Z");
    private static final UUID ADMIN = UUID.randomUUID();
    private static final UUID USER = UUID.randomUUID();

    private final InMemoryEntitlementGrants grants = new InMemoryEntitlementGrants();
    private final GrantEntitlement grant = new GrantEntitlement(grants, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void givesFromNowUntilTheChosenEndAndKeepsTheReason() {
        EntitlementGrant given = grant.grant(ADMIN, USER, Entitlement.PLUS, NOW.plus(Duration.ofDays(30)), "  장애 보상 ")
                .orElseThrow();

        assertThat(given.startsAt()).isEqualTo(NOW);
        assertThat(given.grantedBy()).isEqualTo(ADMIN);
        assertThat(given.reason()).isEqualTo("장애 보상");
        assertThat(grants.findAllByUserId(USER)).containsExactly(given);
    }

    @Test
    void refusesAnEndInThePastOrMoreThanAYearAhead() {
        assertThatThrownBy(() -> grant.grant(ADMIN, USER, Entitlement.PLUS, NOW, "보상"))
                .isInstanceOf(InvalidEntitlementGrantException.class);
        assertThatThrownBy(() -> grant.grant(ADMIN, USER, Entitlement.PLUS, NOW.plus(Duration.ofDays(400)), "보상"))
                .isInstanceOf(InvalidEntitlementGrantException.class);
    }

    /** 나중에 "이 사람은 왜 Plus인가"에 답할 곳이 이것뿐이다. */
    @Test
    void refusesAGrantWithoutAReason() {
        assertThatThrownBy(() -> grant.grant(ADMIN, USER, Entitlement.PLUS, NOW.plus(Duration.ofDays(3)), " "))
                .isInstanceOf(InvalidEntitlementGrantException.class);
    }

    @Test
    void givesNothingToAMissingMember() {
        grants.markMissing(USER);

        assertThat(grant.grant(ADMIN, USER, Entitlement.AD_FREE, NOW.plus(Duration.ofDays(3)), "보상"))
                .isEmpty();
    }
}
