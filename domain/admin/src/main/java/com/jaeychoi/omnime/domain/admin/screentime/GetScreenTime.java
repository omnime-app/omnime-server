package com.jaeychoi.omnime.domain.admin.screentime;

import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.admin.behavior.BehaviorEventRepository;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 사용 행동 › 화면 머문 시간. 전부 앱 이벤트에서 센다 — 탭 체류는 {@code tab_viewed}의 {@code prev_tab}·{@code prev_seconds}(앱이
 * 배경에 있던 시간을 뺀 것), 한 번 사용은 {@code app_backgrounded.foreground_seconds}, AI 체류는 같은 세션의 {@code conversation_opened} →
 * 다음 {@code conversation_closed}.
 *
 * <p><b>자리와 칸을 서버가 정해 빈 것도 0으로 채운다.</b> 네 자리({@link #TABS})는 늘 이 순서로 있고, 길이 칸은 {@link #SESSION_BOUNDS}
 * 전부, 하루 계열은 기간의 모든 UTC 날짜 × 네 자리다. 빠지면 화면에서 "아무도 안 왔다"와 "그런 자리가 없다"가 같아 보인다.
 */
@RequiredArgsConstructor
public class GetScreenTime {

    static final List<String> TABS = List.of("upcoming", "calendar", "settings", "ai");
    static final List<Integer> SESSION_BOUNDS = List.of(0, 10, 30, 60, 180, 300, 600);
    static final Duration AI_VISIT_LIMIT = Duration.ofMinutes(30);

    private final ScreenTimeRepository screenTime;
    private final BehaviorEventRepository events;

    public ScreenTime of(MetricWindow window, EventFilter filter) {
        return new ScreenTime(
                window,
                filter,
                events.measuredSince(),
                screenTime.summary(window, filter),
                TabTime.withShares(tabs(screenTime.tabs(window, filter, AI_VISIT_LIMIT))),
                histogram(screenTime.sessionLengths(window, filter, SESSION_BOUNDS)),
                daily(window, screenTime.daily(window, filter, AI_VISIT_LIMIT)),
                TabTransition.withShares(screenTime.transitions(window, filter)));
    }

    /** 네 자리를 정해진 순서로 두고, 앱이 새 자리를 보내기 시작했으면 그 뒤에 잇는다 — 서버 배포 없이 보이게. */
    private static List<TabTime> tabs(List<TabTime> counted) {
        Map<String, TabTime> byTab = new LinkedHashMap<>();
        TABS.forEach(tab -> byTab.put(tab, new TabTime(tab, 0, 0, 0, 0, 0)));
        counted.forEach(tab -> byTab.put(tab.tab(), tab));
        return List.copyOf(byTab.values());
    }

    private static List<SessionLengthBucket> histogram(List<SessionLengthBucket> counted) {
        Map<Integer, Long> byBound = new HashMap<>();
        counted.forEach(bucket -> byBound.put(bucket.lowerBoundSeconds(), bucket.sessions()));
        return SESSION_BOUNDS.stream()
                .map(bound -> new SessionLengthBucket(bound, byBound.getOrDefault(bound, 0L)))
                .toList();
    }

    private static List<TabDay> daily(MetricWindow window, List<TabDay> counted) {
        Map<LocalDate, Map<String, Long>> byDay = new HashMap<>();
        counted.forEach(row ->
                byDay.computeIfAbsent(row.day(), ignored -> new HashMap<>()).put(row.tab(), row.seconds()));
        List<String> tabs = new ArrayList<>(TABS);
        counted.stream()
                .map(TabDay::tab)
                .distinct()
                .filter(tab -> !tabs.contains(tab))
                .forEach(tabs::add);
        List<TabDay> filled = new ArrayList<>();
        for (LocalDate day : window.utcDays()) {
            Map<String, Long> seconds = byDay.getOrDefault(day, Map.of());
            tabs.forEach(tab -> filled.add(new TabDay(day, tab, seconds.getOrDefault(tab, 0L))));
        }
        return List.copyOf(filled);
    }
}
