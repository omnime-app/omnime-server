package com.jaeychoi.omnime.domain.admin.home;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.admin.cost.AiCostRepository;
import com.jaeychoi.omnime.domain.admin.cost.CostAssumptions;
import com.jaeychoi.omnime.domain.admin.metrics.CountDelta;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetricsRepository;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationCounting;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationMetricsRepository;

import lombok.RequiredArgsConstructor;

/**
 * 홈 › 한눈에. 숫자마다의 뜻은 {@link Home}에 있다.
 *
 * <p><b>"이번 달"도 서버가 정하지 않는다.</b> 운영자의 시간대에서 이번 달이 언제 시작하는지는 콘솔이 안다 — {@code monthFrom}을
 * 주지 않았을 때만 기간 끝이 든 UTC 달의 1일로 채운다.
 */
@RequiredArgsConstructor
public class GetHome {

    /** 밀렸다고 볼 문턱. 복구 스윕이 1분마다 도는 것을 감안해 넉넉히 잡는다. */
    private static final Duration PENDING_OVERDUE = Duration.ofMinutes(5);

    private static final Duration RUNNING_OVERDUE = Duration.ofMinutes(10);

    /** 한눈에의 AI 퍼널은 앞 네 단계다. 다시 사용(⑤)은 7일을 기다려야 해서 오늘 화면에 맞지 않는다. */
    private static final int FUNNEL_STEPS = 4;

    private final HomeMetricsRepository home;
    private final OverviewMetricsRepository overview;
    private final RegistrationMetricsRepository registrations;
    private final AiCostRepository costs;
    private final CostAssumptions assumptions;
    private final Clock clock;

    public Home of(MetricWindow window, Instant monthFrom, EventFilter filter) {
        Instant now = clock.instant();
        MetricWindow previous = window.previous();
        boolean excludeTestUsers = filter.excludeTestUsers();
        HomeMetricsRepository.Tally requests = home.userRequests(window, excludeTestUsers);
        HomeMetricsRepository.Tally previousRequests = home.userRequests(previous, excludeTestUsers);
        HomeMetricsRepository.ProposalTally proposals = home.proposals(window, excludeTestUsers);
        HomeMetricsRepository.ProposalTally previousProposals = home.proposals(previous, excludeTestUsers);
        List<FunnelStep> funnel = registrations
                .aiFunnel(window, RegistrationCounting.SESSION, Optional.empty(), filter)
                .subList(0, FUNNEL_STEPS);
        return new Home(
                now,
                window,
                new CountDelta(
                        home.countSignups(window, excludeTestUsers), home.countSignups(previous, excludeTestUsers)),
                new CountDelta(
                        home.countActiveUsers(window, excludeTestUsers),
                        home.countActiveUsers(previous, excludeTestUsers)),
                new CountDelta(requests.users(), previousRequests.users()),
                new CountDelta(requests.count(), previousRequests.count()),
                new CountDelta(proposals.registered(), previousProposals.registered()),
                proposals.registrationRate(),
                aiCost(window, monthFrom, excludeTestUsers),
                overview.countRunningStartedBefore(now.minus(RUNNING_OVERDUE)),
                overview.countPendingOlderThan(now.minus(PENDING_OVERDUE)),
                overview.countOpenInquiries(),
                home.byHour(window, excludeTestUsers),
                List.copyOf(funnel));
    }

    private HomeAiCost aiCost(MetricWindow window, Instant monthFrom, boolean excludeTestUsers) {
        Instant from = monthFrom != null ? monthFrom : monthStartOf(window.to());
        AiCostRepository.Totals totals = costs.totals(new MetricWindow(from, window.to()), excludeTestUsers);
        long costKrw = assumptions.krw(totals.userInitiatedUsd().add(totals.automaticUsd()));
        return new HomeAiCost(
                from,
                costKrw,
                assumptions.assumedMonthlyRevenueKrw(),
                assumptions.revenueShareLimit(),
                assumptions.costLineKrw(),
                assumptions.revenueShare(costKrw));
    }

    /** 끝은 반쯤 열린 경계라 1일 0시에 딱 떨어지면 앞 달이다. */
    static Instant monthStartOf(Instant to) {
        return LocalDate.ofInstant(to.minusNanos(1), ZoneOffset.UTC)
                .withDayOfMonth(1)
                .atStartOfDay(ZoneOffset.UTC)
                .toInstant();
    }
}
