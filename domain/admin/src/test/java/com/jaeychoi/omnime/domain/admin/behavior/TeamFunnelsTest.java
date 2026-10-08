package com.jaeychoi.omnime.domain.admin.behavior;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.feature.BehaviorFeature;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelValueCount;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

/** 분석 › 모임 — 앱 이벤트 퍼널 끝에 서버 표의 단계가 붙고, 이벤트 이름은 기획 4절 그대로다. */
class TeamFunnelsTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-10-08T00:00:00Z"));

    @Test
    void createAndJoinEndWithServerCountsAndCarryRates() {
        List<List<BehaviorStep>> asked = new ArrayList<>();
        List<String> brokenDown = new ArrayList<>();
        BehaviorEventRepository events = new BehaviorEventRepository() {
            @Override
            public Optional<Instant> measuredSince() {
                return Optional.empty();
            }

            @Override
            public long activeUsers(MetricWindow window, EventFilter filter) {
                return 0;
            }

            @Override
            public List<FunnelStep> countCumulative(List<BehaviorStep> steps, MetricWindow window, EventFilter filter) {
                asked.add(steps);
                return steps.stream()
                        .map(step -> new FunnelStep(step.name(), 10, 12))
                        .toList();
            }

            @Override
            public List<AbandonedEntry> abandonedEntries(MetricWindow window, EventFilter filter) {
                return List.of();
            }
        };
        FunnelRepository funnels = new FunnelRepository() {
            @Override
            public List<FunnelStep> countSteps(
                    List<FunnelStepDefinition> steps, MetricWindow window, FunnelMode mode, EventFilter filter) {
                return steps.stream()
                        .map(step -> new FunnelStep(step.name(), 4, 6))
                        .toList();
            }

            @Override
            public List<FunnelValueCount> breakDownBy(
                    String name, String propKey, MetricWindow window, EventFilter filter) {
                brokenDown.add(name + "." + propKey);
                return List.of();
            }
        };
        TeamFunnelServerCounts server = new TeamFunnelServerCounts() {
            @Override
            public long ownersWithFirstMember(MetricWindow window, boolean excludeTestUsers) {
                return 5;
            }

            @Override
            public long approvedApplicants(MetricWindow window, boolean excludeTestUsers) {
                return 2;
            }
        };

        TeamFunnels result = new GetTeamFunnels(events, funnels, server).of(WINDOW, EventFilter.none());

        assertThat(asked.get(0))
                .extracting(BehaviorStep::event)
                .containsExactly("tab_viewed", "team_create_started", "team_created", "team_invite_shared");
        assertThat(asked.get(1).get(2).events()).containsExactly("team_joined", "team_join_requested");
        assertThat(result.create())
                .extracting(
                        FunnelStep::name, FunnelStep::users, step -> step.rate().orElse(null))
                .endsWith(tuple("server_first_member_joined", 5L, 0.5));
        assertThat(result.join()).last().extracting(FunnelStep::name).isEqualTo("server_approved");
        assertThat(result.timePolls())
                .extracting(FunnelStep::name)
                .containsExactly("time_poll_created", "time_poll_answered", "time_poll_decided");
        assertThat(brokenDown)
                .containsExactly(
                        "team_invite_resolved.result", "team_schedule_responded.action", "time_poll_managed.action");
    }

    @Test
    void theFeatureCatalogHasTheTeamAndSafetyGroups() {
        assertThat(BehaviorFeature.find("team_invite_resolved")).get().satisfies(feature -> {
            assertThat(feature.group()).isEqualTo("team");
            assertThat(feature.breakdownProps()).containsExactly("via", "result");
        });
        assertThat(BehaviorFeature.find("report_submitted")).get().satisfies(feature -> assertThat(
                        feature.breakdownProps())
                .containsExactly("target", "reason", "also_blocked"));
        assertThat(BehaviorFeature.find("user_unblocked"))
                .get()
                .extracting(BehaviorFeature::group)
                .isEqualTo("safety");
    }
}
