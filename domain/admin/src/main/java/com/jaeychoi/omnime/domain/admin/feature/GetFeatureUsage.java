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
 * <p>여기 이름이 있는 이벤트는 1.10.0 앱이 보내는 것이다(2026-09-29 계약). 탭 오가기(옛 탭 사용)는 {@code tabs}로 옮겨 왔다.
 */
@RequiredArgsConstructor
public class GetFeatureUsage {

    private static final List<Item> ITEMS = List.of(
            Item.event("memo", "memo_saved"),
            Item.event("memo", "memo_sent"),
            Item.server("memo", ServerFeature.MEMO_REQUESTS),
            Item.event("share", "share_link_created"),
            Item.event("share", "share_link_changed"),
            Item.server("share", ServerFeature.SHARE_LINKS_CREATED),
            Item.server("share", ServerFeature.SHARE_JOINS),
            Item.event("calendar_sync", "calendar_import_connected"),
            Item.event("calendar_sync", "calendar_import_synced"),
            Item.server("calendar_sync", ServerFeature.CALENDAR_ACCOUNTS_CONNECTED),
            Item.server("calendar_sync", ServerFeature.CALENDAR_EVENTS_LINKED),
            Item.event("course", "course_stops_added"),
            Item.event("course", "course_stop_edited"),
            Item.event("course", "course_stop_deleted"),
            Item.event("course", "course_map_opened"),
            Item.event("course", "course_view_changed"),
            Item.server("course", ServerFeature.COURSE_STOPS_SAVED),
            Item.server("course", ServerFeature.COURSE_EDITS_REGISTERED),
            Item.event("challenge", "challenge_stopped"),
            Item.server("challenge", ServerFeature.CHALLENGE_CHECKS),
            // 캘린더에서 일정을 끌어 옮긴 것. 반복 끌기만의 이벤트는 앱에 없어(2026-09-29 확인) 끌기 전체를 센다.
            Item.event("recurring_drag", "event_moved"),
            Item.event("search", "search_opened"),
            Item.event("search", "search_used"),
            Item.event("widget", "widget_opened"),
            Item.event("tabs", "tab_viewed"),
            Item.event("tabs", "calendar_mode_changed"));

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
