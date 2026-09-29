package com.jaeychoi.omnime.domain.admin.cost;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class GetAiCostTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-09-01T00:00:00Z"), Instant.parse("2026-09-04T00:00:00Z"));
    private static final UUID FREE_USER = UUID.randomUUID();
    private static final UUID PLUS_USER = UUID.randomUUID();

    private final CostAssumptions assumptions = new CostAssumptions(new BigDecimal("1400"), 100_000, 0.13);

    @Test
    @DisplayName("달러를 원 정수로 옮기고, 단위당 값은 소수 한 자리다")
    void convertsDollarsToWholeWonAndPerUnitToOneDecimal() {
        AiCost cost = new GetAiCost(repository(), budgets(), assumptions).of(WINDOW, true);

        assertThat(cost.userInitiatedKrw()).isEqualTo(1400);
        assertThat(cost.automaticKrw()).isEqualTo(700);
        assertThat(cost.totalKrw()).isEqualTo(2100);
        assertThat(cost.costPerRequestKrw()).isEqualTo(700.0);
        assertThat(cost.costPerActiveUserKrw()).isEqualTo(525.0);
        assertThat(cost.userInitiatedShare()).isEqualTo(1400d / 2100);
        assertThat(cost.costLineKrw()).isEqualTo(13_000);
        assertThat(cost.revenueShare()).contains(0.021);
    }

    @Test
    @DisplayName("예산 선은 사람마다 제 요금제의 예산과 견준다")
    void usersOverBudgetCompareEachUserWithTheirOwnPlan() {
        AiCost cost = new GetAiCost(repository(), budgets(), assumptions).of(WINDOW, true);

        assertThat(cost.usersOverBudget())
                .as("무료 60원을 넘은 사람만, Plus 693원은 넘지 않았다")
                .isEqualTo(1);
    }

    @Test
    @DisplayName("날마다의 비용은 빈 날도 0으로 채우고 쌓인 비용을 함께 준다")
    void dailyFillsEmptyDaysAndAccumulates() {
        AiCost cost = new GetAiCost(repository(), budgets(), assumptions).of(WINDOW, true);

        assertThat(cost.daily())
                .containsExactly(
                        new DailyCost(LocalDate.parse("2026-09-01"), 1400, 1400),
                        new DailyCost(LocalDate.parse("2026-09-02"), 0, 1400),
                        new DailyCost(LocalDate.parse("2026-09-03"), 700, 2100));
    }

    @Test
    @DisplayName("가정 매출을 정하지 않았으면 비율을 비워 둔다")
    void leavesTheShareEmptyWithoutAssumedRevenue() {
        CostAssumptions unset = new CostAssumptions(new BigDecimal("1400"), 0, 0.13);

        assertThat(unset.revenueShare(2100)).isEmpty();
        assertThat(unset.costLineKrw()).isZero();
        assertThatThrownBy(() -> new CostAssumptions(BigDecimal.ZERO, 0, 0.13))
                .isInstanceOf(IllegalArgumentException.class);
        assertThat(GetAiCost.perUnit(10, 3)).isEqualTo(3.3);
        assertThat(GetAiCost.perUnit(10, 0)).isZero();
    }

    private AiBudgets budgets() {
        return new AiBudgets() {
            @Override
            public long monthlyBudgetKrw(UUID userId) {
                return userId.equals(PLUS_USER) ? 693 : 60;
            }

            @Override
            public long lowestMonthlyBudgetKrw() {
                return 60;
            }
        };
    }

    private AiCostRepository repository() {
        return new AiCostRepository() {
            @Override
            public Totals totals(MetricWindow window, boolean excludeTestUsers) {
                return new Totals(new BigDecimal("1.0"), new BigDecimal("0.5"), 7, 1);
            }

            @Override
            public List<DailyUsd> daily(MetricWindow window, boolean excludeTestUsers) {
                return List.of(
                        new DailyUsd(LocalDate.parse("2026-09-01"), new BigDecimal("1.0")),
                        new DailyUsd(LocalDate.parse("2026-09-03"), new BigDecimal("0.5")));
            }

            @Override
            public List<PromptModelUsd> byPromptModel(MetricWindow window, boolean excludeTestUsers) {
                return List.of(new PromptModelUsd("create-v3", "gpt-4.1-mini", 3, new BigDecimal("1.0")));
            }

            @Override
            public List<UserUsd> usersAtLeast(MetricWindow window, BigDecimal minimumUsd, boolean excludeTestUsers) {
                assertThat(minimumUsd).isEqualByComparingTo(new BigDecimal("0.04285714"));
                Map<UUID, BigDecimal> spent =
                        Map.of(FREE_USER, new BigDecimal("0.05"), PLUS_USER, new BigDecimal("0.3"));
                return spent.entrySet().stream()
                        .map(entry -> new UserUsd(entry.getKey(), entry.getValue()))
                        .toList();
            }

            @Override
            public long countRequests(MetricWindow window, boolean excludeTestUsers) {
                return 3;
            }

            @Override
            public long countActiveUsers(MetricWindow window, boolean excludeTestUsers) {
                return 4;
            }
        };
    }
}
