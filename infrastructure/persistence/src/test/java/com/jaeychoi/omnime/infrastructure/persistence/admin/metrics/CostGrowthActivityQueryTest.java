package com.jaeychoi.omnime.infrastructure.persistence.admin.metrics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.jdbc.JdbcTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import com.jaeychoi.omnime.domain.admin.activity.ActivityKind;
import com.jaeychoi.omnime.domain.admin.activity.ActivityRecord;
import com.jaeychoi.omnime.domain.admin.activity.ActivityTimelineRepository;
import com.jaeychoi.omnime.domain.admin.cost.AiCostRepository;
import com.jaeychoi.omnime.domain.admin.feature.FeatureItem;
import com.jaeychoi.omnime.domain.admin.feature.ServerFeature;
import com.jaeychoi.omnime.domain.admin.growth.ActivationRepository;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.metrics.ProposalKindOutcome;
import com.jaeychoi.omnime.infrastructure.persistence.MigratedPostgres;

/** 비용·활성화·기능·회원 활동·조치별 품질의 값을 실제 Postgres에서 본다. */
@JdbcTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Testcontainers
class CostGrowthActivityQueryTest {

    private static final Instant FROM = Instant.parse("2026-09-10T00:00:00Z");
    private static final Instant TO = Instant.parse("2026-09-12T00:00:00Z");
    private static final Instant T = Instant.parse("2026-09-10T10:00:00Z");

    @Container
    private static final MigratedPostgres POSTGRES = new MigratedPostgres();

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        POSTGRES.describeTo(registry);
    }

    @Autowired
    private JdbcTemplate jdbc;

    private AdminRows rows;
    private final MetricWindow window = new MetricWindow(FROM, TO);

    @BeforeEach
    void setUp() {
        rows = new AdminRows(jdbc);
        rows.clear();
    }

    @Test
    @DisplayName("비용은 사람이 누른 것과 자동을 나눠 더하고, 비용이 빈 부름은 0으로 더해 따로 센다")
    void costTotalsSplitUserInitiatedAndAutomatic() {
        UUID user = rows.user(FROM.minus(Duration.ofDays(3)));
        UUID tester = rows.user(FROM.minus(Duration.ofDays(3)));
        rows.markTest(tester);
        rows.usage(user, "create-v3", "gpt-4.1-mini", new BigDecimal("0.0010"), false, T);
        rows.usage(user, "gate-v1", "gemini", new BigDecimal("0.0002"), true, T.plus(Duration.ofDays(1)));
        rows.usage(user, "gate-v1", "gemini", null, true, T);
        rows.usage(tester, "create-v3", "gpt-4.1-mini", new BigDecimal("1"), false, T);
        JdbcAiCostRepository costs = new JdbcAiCostRepository(jdbc);

        AiCostRepository.Totals totals = costs.totals(window, true);

        assertThat(totals.userInitiatedUsd()).isEqualByComparingTo("0.0010");
        assertThat(totals.automaticUsd()).isEqualByComparingTo("0.0002");
        assertThat(totals.calls()).isEqualTo(3);
        assertThat(totals.unpricedCalls()).isEqualTo(1);
        assertThat(costs.daily(window, true))
                .extracting(AiCostRepository.DailyUsd::date)
                .containsExactly(LocalDate.parse("2026-09-10"), LocalDate.parse("2026-09-11"));
        assertThat(costs.byPromptModel(window, true))
                .extracting(AiCostRepository.PromptModelUsd::prompt, AiCostRepository.PromptModelUsd::calls)
                .containsExactly(tuple("create-v3", 1L), tuple("gate-v1", 2L));
        assertThat(costs.usersAtLeast(window, new BigDecimal("0.0012"), true))
                .extracting(AiCostRepository.UserUsd::userId)
                .containsExactly(user);
        assertThat(costs.usersAtLeast(window, new BigDecimal("0.0013"), true)).isEmpty();
    }

    @Test
    @DisplayName("활성화는 기간 안 가입자 가운데 7일 안의 첫 요청·첫 등록을 센다")
    void activationFollowsTheSignupCohort() {
        UUID onboarded = rows.user(T);
        UUID late = rows.user(T.plusSeconds(60));
        rows.user(FROM.minus(Duration.ofDays(20)));
        rows.event(onboarded, "onboarding_completed", T.minusSeconds(30), "{}");
        rows.job(onboarded, "text", "DONE", T.plus(Duration.ofDays(2)), null);
        rows.schedule(onboarded, "MANUAL", T.plus(Duration.ofDays(3)));
        rows.job(late, "text", "DONE", T.plus(Duration.ofDays(8)), null);
        UUID accepted = rows.proposal(late, "CREATE", "ACCEPTED", null, null, T.plus(Duration.ofDays(1)));
        rows.resolvedAt(accepted, T.plus(Duration.ofDays(1)));

        ActivationRepository.Counts counts = new JdbcActivationRepository(jdbc)
                .count(window, Duration.ofDays(7), T.plus(Duration.ofDays(10)), EventFilter.none());

        assertThat(counts)
                .as("7일 안에 요청하고 등록까지 한 사람은 onboarded 하나 — late는 7일 안에 요청하지 않았다")
                .isEqualTo(new ActivationRepository.Counts(2, 2, 1, 1, 2, 1, 1));
    }

    @Test
    @DisplayName("메모 요청은 메모를 함께 보낸 사용자 요청이다")
    void memoRequestsAreUserRequestsCarryingMemos() {
        UUID user = rows.user(FROM.minus(Duration.ofDays(3)));
        UUID withMemo = rows.job(user, "text", "DONE", T, null);
        rows.memoMessage(withMemo, user, T);
        rows.job(user, "text", "DONE", T, null);

        assertThat(new JdbcFeatureUsageRepository(jdbc).count(ServerFeature.MEMO_REQUESTS, window, true))
                .isEqualTo(new FeatureItem("memo_requests", FeatureItem.SERVER, 1, 1));
    }

    @Test
    @DisplayName("조치별 품질은 등록·거절·대기를 세고 고쳐진 제안은 뺀다")
    void qualityByKindCountsRegisteredRejectedAndPending() {
        UUID user = rows.user(FROM.minus(Duration.ofDays(3)));
        rows.proposal(user, "CREATE", "ACCEPTED", null, null, T);
        rows.proposal(user, "CREATE", "REJECTED", "AUTOMATION_MODE", null, T);
        rows.proposal(user, "CREATE", "CORRECTED", "AUTOMATION_MODE", null, T);
        rows.proposal(user, "CANCEL", "PENDING", "AUTOMATION_MODE", null, T);

        assertThat(new JdbcInterpretationQualityRepository(jdbc).outcomesByKind(window))
                .containsExactly(ProposalKindOutcome.of("CREATE", 1, 1, 0), ProposalKindOutcome.of("CANCEL", 0, 0, 1));
    }

    @Test
    @DisplayName("회원 활동은 요청·등록·거절·설정을 새것부터 섞고, 커서 뒤부터 이어 준다")
    void timelineMergesKindsNewestFirstAndPagesByCursor() {
        UUID user = rows.user(FROM.minus(Duration.ofDays(3)));
        UUID group = UUID.randomUUID();
        UUID registered = rows.proposal(user, "CREATE", "ACCEPTED", "AUTOMATION_MODE", group, T);
        UUID rejected = rows.proposal(user, "CREATE", "REJECTED", "AUTOMATION_MODE", group, T);
        rows.resolvedAt(registered, T.plusSeconds(120));
        rows.resolvedAt(rejected, T.plusSeconds(180));
        rows.job(user, "image", "DONE", T.minusSeconds(10), registered);
        rows.schedule(user, "MANUAL", T.plusSeconds(240));
        rows.automation(user, "MANUAL", T.plusSeconds(300));
        JdbcActivityTimelineRepository timeline = new JdbcActivityTimelineRepository(jdbc);

        List<ActivityRecord> first = timeline.findBefore(user, Optional.empty(), 3);

        assertThat(timeline.userExists(user)).isTrue();
        assertThat(first)
                .extracting(ActivityRecord::kind, ActivityRecord::subject, ActivityRecord::detail)
                .containsExactly(
                        tuple(ActivityKind.SETTING, "automation", "MANUAL"),
                        tuple(ActivityKind.REGISTRATION, "MANUAL", "manual"),
                        tuple(ActivityKind.REJECTION, "CREATE", null));
        ActivityRecord last = first.getLast();
        List<ActivityRecord> next = timeline.findBefore(
                user, Optional.of(new ActivityTimelineRepository.Position(last.at(), last.key())), 3);
        assertThat(next)
                .extracting(
                        ActivityRecord::kind, ActivityRecord::detail, ActivityRecord::found, ActivityRecord::registered)
                .containsExactly(
                        tuple(ActivityKind.REGISTRATION, "tapped", 0L, 0L),
                        tuple(ActivityKind.REQUEST, "found", 2L, 1L));
        assertThat(next.getLast().subject()).isEqualTo("image");
    }
}
