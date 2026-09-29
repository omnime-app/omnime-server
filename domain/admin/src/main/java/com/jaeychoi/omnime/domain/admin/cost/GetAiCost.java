package com.jaeychoi.omnime.domain.admin.cost;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/** AI › 비용. 숫자마다의 뜻은 {@link AiCost}에 있다. */
@RequiredArgsConstructor
public class GetAiCost {

    private final AiCostRepository costs;
    private final AiBudgets budgets;
    private final CostAssumptions assumptions;

    public AiCost of(MetricWindow window, boolean excludeTestUsers) {
        AiCostRepository.Totals totals = costs.totals(window, excludeTestUsers);
        long userInitiatedKrw = assumptions.krw(totals.userInitiatedUsd());
        long automaticKrw = assumptions.krw(totals.automaticUsd());
        long totalKrw = assumptions.krw(totals.userInitiatedUsd().add(totals.automaticUsd()));
        long requests = costs.countRequests(window, excludeTestUsers);
        long activeUsers = costs.countActiveUsers(window, excludeTestUsers);
        return new AiCost(
                window,
                excludeTestUsers,
                assumptions.krwPerUsd(),
                totalKrw,
                totals.calls(),
                totals.unpricedCalls(),
                requests,
                perUnit(totalKrw, requests),
                activeUsers,
                perUnit(totalKrw, activeUsers),
                userInitiatedKrw,
                automaticKrw,
                share(userInitiatedKrw, userInitiatedKrw + automaticKrw),
                share(automaticKrw, userInitiatedKrw + automaticKrw),
                usersOverBudget(window, excludeTestUsers),
                assumptions.assumedMonthlyRevenueKrw(),
                assumptions.revenueShareLimit(),
                assumptions.costLineKrw(),
                assumptions.revenueShare(totalKrw),
                daily(window, costs.daily(window, excludeTestUsers)),
                costs.byPromptModel(window, excludeTestUsers).stream()
                        .map(row ->
                                new PromptModelCost(row.prompt(), row.model(), row.calls(), assumptions.krw(row.usd())))
                        .toList());
    }

    /**
     * 가장 작은 예산에 닿은 사람만 읽어 온 뒤 사람마다 제 요금제의 예산과 견준다. 모든 사람의 요금제를 풀면 활성 사용자 수만큼 결제
     * 조회가 돈다.
     */
    private long usersOverBudget(MetricWindow window, boolean excludeTestUsers) {
        BigDecimal lowest = assumptions.usd(budgets.lowestMonthlyBudgetKrw());
        return costs.usersAtLeast(window, lowest, excludeTestUsers).stream()
                .filter(user -> assumptions.krw(user.usd()) >= budgets.monthlyBudgetKrw(user.userId()))
                .count();
    }

    /** 기간이 걸친 UTC 날마다 한 칸. 끝은 반쯤 열린 경계라 자정에 딱 떨어지면 그 날은 들어가지 않는다. */
    private List<DailyCost> daily(MetricWindow window, List<AiCostRepository.DailyUsd> rows) {
        Map<LocalDate, BigDecimal> byDate = new HashMap<>();
        rows.forEach(row -> byDate.merge(row.date(), row.usd(), BigDecimal::add));
        LocalDate first = LocalDate.ofInstant(window.from(), ZoneOffset.UTC);
        LocalDate last = LocalDate.ofInstant(window.to().minusNanos(1), ZoneOffset.UTC);
        List<DailyCost> days = new ArrayList<>();
        BigDecimal cumulative = BigDecimal.ZERO;
        for (LocalDate day = first; !day.isAfter(last); day = day.plusDays(1)) {
            BigDecimal usd = byDate.getOrDefault(day, BigDecimal.ZERO);
            cumulative = cumulative.add(usd);
            days.add(new DailyCost(day, assumptions.krw(usd), assumptions.krw(cumulative)));
        }
        return List.copyOf(days);
    }

    /** 소수 한 자리. 나눌 것이 없으면 0이다. */
    static double perUnit(long krw, long units) {
        return units == 0 ? 0d : Math.round((double) krw / units * 10) / 10d;
    }

    static double share(long part, long whole) {
        return whole == 0 ? 0d : (double) part / whole;
    }
}
