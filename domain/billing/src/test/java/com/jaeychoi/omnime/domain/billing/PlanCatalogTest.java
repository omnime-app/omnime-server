package com.jaeychoi.omnime.domain.billing;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class PlanCatalogTest {

    private static final PlanLimits.Sharing SHARING = new PlanLimits.Sharing(10, 3, List.of(Duration.ofHours(1)), 1);

    private static final PlanLimits FREE = new PlanLimits(
            30,
            1,
            3,
            30,
            1000,
            5,
            10,
            500,
            30,
            500,
            1000,
            false,
            Duration.ofHours(1),
            Duration.ofHours(2),
            SHARING,
            5,
            10);
    private static final PlanLimits PLUS = new PlanLimits(
            300,
            3,
            20,
            180,
            5000,
            5,
            20,
            1500,
            100,
            1500,
            3000,
            true,
            Duration.ofMinutes(10),
            Duration.ofMinutes(30),
            SHARING,
            5,
            10);

    @Test
    void refusesToStartWhenAPlanHasNoLimits() {
        assertThatThrownBy(() -> new PlanCatalog(Map.of(PlanId.FREE, FREE)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("plus");
    }

    @Test
    void refusesALimitOfZeroBecauseItSilentlyMakesAPlanThatCanDoNothing() {
        assertThatThrownBy(() -> new PlanLimits(
                        0,
                        1,
                        3,
                        30,
                        1000,
                        5,
                        10,
                        500,
                        30,
                        500,
                        1000,
                        false,
                        Duration.ofHours(1),
                        Duration.ofHours(2),
                        SHARING,
                        5,
                        10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("monthlyInterpretations");
    }

    @Test
    void refusesAZeroMemoLimitBecauseNoMemoCouldEverBeWritten() {
        assertThatThrownBy(() -> new PlanLimits(
                        30,
                        1,
                        3,
                        30,
                        1000,
                        5,
                        10,
                        500,
                        0,
                        500,
                        1000,
                        false,
                        Duration.ofHours(1),
                        Duration.ofHours(2),
                        SHARING,
                        5,
                        10))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("maxMemos");
    }
}
