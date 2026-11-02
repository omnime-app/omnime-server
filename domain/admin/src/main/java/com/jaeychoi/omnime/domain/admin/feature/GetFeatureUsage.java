package com.jaeychoi.omnime.domain.admin.feature;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelRepository;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStep;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelStepDefinition;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 기능 › 기능 사용. "이 기능을 쓰나"를 묶음마다 앱 이벤트와 서버 기록으로 함께 센다 — 서버가 아는 사실(요청·링크·연결·체크)은
 * 서버 기록에서 세고, 화면에서 한 손짓만 앱 이벤트로 센다.
 *
 * <p><b>항목과 순서를 서버가 든다.</b> 콘솔은 받은 순서대로 그린다. 이벤트는 퍼널과 같은 포트로 센다 — 같은 이벤트를 두 질의가
 * 다르게 세면 두 화면의 숫자가 어긋난다. 이벤트 항목의 {@code count}는 이벤트 수, {@code users}는 보낸 사람 수다.
 *
 * <p>묶음 열쇠는 카탈로그({@code analytics/catalog.yml})의 묶음과 같다 — 콘솔은 묶음 이름을 카탈로그에서 읽는다. 이벤트 이름은 2026-11-02 앱
 * 이벤트 전면 수정 뒤의 것이다(옛 {@code search_opened}는 {@code screen_viewed}로 바뀌어 이 목록에서 빠졌다).
 */
@RequiredArgsConstructor
public class GetFeatureUsage {

    private static final List<Item> ITEMS = List.of(
            Item.event("memo", "memo_saved"),
            Item.server("memo", ServerFeature.MEMO_REQUESTS),
            Item.event("share", "share_link_created"),
            Item.event("share", "share_link_changed"),
            Item.server("share", ServerFeature.SHARE_LINKS_CREATED),
            Item.server("share", ServerFeature.SHARE_JOINS),
            Item.event("sync", "calendar_sync_changed"),
            Item.event("sync", "calendar_import_connected"),
            Item.event("sync", "calendar_import_synced"),
            Item.server("sync", ServerFeature.CALENDAR_ACCOUNTS_CONNECTED),
            Item.server("sync", ServerFeature.CALENDAR_EVENTS_LINKED),
            Item.event("course", "course_stops_added"),
            Item.event("course", "course_stop_edited"),
            Item.event("course", "course_stop_deleted"),
            Item.event("course", "course_map_opened"),
            Item.event("course", "course_view_changed"),
            Item.server("course", ServerFeature.COURSE_STOPS_SAVED),
            Item.server("course", ServerFeature.COURSE_EDITS_REGISTERED),
            Item.event("challenge", "challenge_stopped"),
            Item.server("challenge", ServerFeature.CHALLENGE_CHECKS),
            Item.event("event", "event_moved"),
            Item.event("calendar", "search_used"),
            Item.event("calendar", "calendar_mode_changed"),
            Item.event("usage", "widget_opened"),
            Item.event("usage", "tab_viewed"));

    private final FunnelRepository events;
    private final FeatureUsageRepository server;

    public FeatureUsage of(MetricWindow window, EventFilter filter) {
        List<Item> eventItems =
                ITEMS.stream().filter(item -> item.feature() == null).toList();
        List<FunnelStep> eventCounts = events.countSteps(
                eventItems.stream()
                        .map(item -> FunnelStepDefinition.single(item.event()))
                        .toList(),
                window,
                FunnelMode.INDEPENDENT,
                filter);
        Map<String, FunnelStep> byEvent = new LinkedHashMap<>();
        eventCounts.forEach(step -> byEvent.put(step.name(), step));

        Map<String, List<FeatureItem>> groups = new LinkedHashMap<>();
        for (Item item : ITEMS) {
            FeatureItem counted;
            if (item.feature() == null) {
                FunnelStep step = byEvent.getOrDefault(item.event(), new FunnelStep(item.event(), 0, 0));
                counted = new FeatureItem(item.event(), FeatureItem.EVENT, step.events(), step.users());
            } else {
                counted = server.count(item.feature(), window, filter.excludeTestUsers());
            }
            groups.computeIfAbsent(item.group(), ignored -> new ArrayList<>()).add(counted);
        }
        return new FeatureUsage(
                window,
                filter,
                groups.entrySet().stream()
                        .map(entry -> new FeatureGroup(entry.getKey(), List.copyOf(entry.getValue())))
                        .toList());
    }

    /** 이 화면의 항목을 정의 순서대로. 다른 화면이 같은 항목을 이어 쓸 때 부른다 — 두 화면이 목록을 따로 들면 한쪽만 늘어난다. */
    static List<Item> items() {
        return ITEMS;
    }

    /** 항목 하나. {@code feature}가 비어 있으면 앱 이벤트 {@code event}를 센다. */
    record Item(String group, String event, ServerFeature feature) {

        static Item event(String group, String event) {
            return new Item(group, event, null);
        }

        static Item server(String group, ServerFeature feature) {
            return new Item(group, null, feature);
        }
    }
}
