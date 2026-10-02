package com.jaeychoi.omnime.domain.admin.screentime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.admin.behavior.AbandonedEntry;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorEventRepository;
import com.jaeychoi.omnime.domain.admin.behavior.BehaviorStep;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

class GetScreenTimeTest {

    private static final MetricWindow WINDOW =
            new MetricWindow(Instant.parse("2026-10-01T00:00:00Z"), Instant.parse("2026-10-03T00:00:00Z"));

    @Test
    @DisplayName("네 자리는 늘 정해진 순서로 있고, 몫은 네 자리 합에 대한 것이다")
    void tabsAlwaysComeInFixedOrderWithShares() {
        ScreenTime screenTime = useCase(new Fixed(
                        List.of(new TabTime("ai", 2, 1, 30, 60, 0), new TabTime("calendar", 5, 2, 40, 180, 0)),
                        List.of(),
                        List.of(),
                        List.of()))
                .of(WINDOW, EventFilter.none());

        assertThat(screenTime.tabs())
                .extracting(TabTime::tab, TabTime::totalSeconds, TabTime::share)
                .containsExactly(
                        tuple("upcoming", 0L, 0.0),
                        tuple("calendar", 180L, 0.75),
                        tuple("settings", 0L, 0.0),
                        tuple("ai", 60L, 0.25));
    }

    @Test
    @DisplayName("길이 칸은 전부, 하루 계열은 기간의 모든 날 × 네 자리를 0으로 채운다")
    void histogramAndDailyAreFilledWithZeros() {
        ScreenTime screenTime = useCase(new Fixed(
                        List.of(),
                        List.of(new SessionLengthBucket(30, 4)),
                        List.of(new TabDay(LocalDate.parse("2026-10-02"), "upcoming", 90)),
                        List.of()))
                .of(WINDOW, EventFilter.none());

        assertThat(screenTime.sessionLengthHistogram())
                .extracting(SessionLengthBucket::lowerBoundSeconds, SessionLengthBucket::sessions)
                .containsExactly(
                        tuple(0, 0L),
                        tuple(10, 0L),
                        tuple(30, 4L),
                        tuple(60, 0L),
                        tuple(180, 0L),
                        tuple(300, 0L),
                        tuple(600, 0L));
        assertThat(screenTime.daily()).hasSize(8);
        assertThat(screenTime.daily())
                .filteredOn(day -> day.seconds() > 0)
                .containsExactly(new TabDay(LocalDate.parse("2026-10-02"), "upcoming", 90));
    }

    @Test
    @DisplayName("이동의 몫은 같은 탭에서 나간 이동 가운데 비율이다")
    void transitionShareIsWithinTheSameOrigin() {
        ScreenTime screenTime = useCase(new Fixed(
                        List.of(),
                        List.of(),
                        List.of(),
                        List.of(
                                new TabTransition("calendar", "upcoming", 3, 0),
                                new TabTransition("calendar", "settings", 1, 0),
                                new TabTransition("upcoming", "calendar", 2, 0))))
                .of(WINDOW, EventFilter.none());

        assertThat(screenTime.transitions())
                .extracting(TabTransition::from, TabTransition::to, TabTransition::share)
                .containsExactly(
                        tuple("calendar", "upcoming", 0.75),
                        tuple("calendar", "settings", 0.25),
                        tuple("upcoming", "calendar", 1.0));
        assertThat(screenTime.measuredSince()).contains(Instant.parse("2026-09-30T00:00:00Z"));
    }

    private static GetScreenTime useCase(ScreenTimeRepository repository) {
        return new GetScreenTime(repository, new BehaviorEventRepository() {
            @Override
            public Optional<Instant> measuredSince() {
                return Optional.of(Instant.parse("2026-09-30T00:00:00Z"));
            }

            @Override
            public long activeUsers(MetricWindow window, EventFilter filter) {
                return 0;
            }

            @Override
            public List<FunnelStep> countCumulative(List<BehaviorStep> steps, MetricWindow window, EventFilter filter) {
                return List.of();
            }

            @Override
            public List<AbandonedEntry> abandonedEntries(MetricWindow window, EventFilter filter) {
                return List.of();
            }
        });
    }

    private record Fixed(
            List<TabTime> tabs, List<SessionLengthBucket> buckets, List<TabDay> days, List<TabTransition> moves)
            implements ScreenTimeRepository {

        @Override
        public ScreenTimeSummary summary(MetricWindow window, EventFilter filter) {
            return new ScreenTimeSummary(0, 0, 0, 0, 0);
        }

        @Override
        public List<TabTime> tabs(MetricWindow window, EventFilter filter, Duration aiVisitLimit) {
            return tabs;
        }

        @Override
        public List<SessionLengthBucket> sessionLengths(
                MetricWindow window, EventFilter filter, List<Integer> lowerBounds) {
            return buckets;
        }

        @Override
        public List<TabDay> daily(MetricWindow window, EventFilter filter, Duration aiVisitLimit) {
            return days;
        }

        @Override
        public List<TabTransition> transitions(MetricWindow window, EventFilter filter) {
            return moves;
        }
    }
}
