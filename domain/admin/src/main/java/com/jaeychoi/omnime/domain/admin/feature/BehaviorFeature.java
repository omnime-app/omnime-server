package com.jaeychoi.omnime.domain.admin.feature;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 사용 행동 › 기능 선택의 항목 하나. {@code key}는 앱 이벤트 이름이거나({@code source = event}) 서버 기록 항목의 이름이다
 * ({@code source = server}, {@link ServerFeature}). 둘은 이름이 겹치지 않는다.
 *
 * <p><b>항목은 기능 사용({@link GetFeatureUsage})의 것을 그대로 잇고 그 뒤에 더한다.</b> 두 화면이 목록을 따로 들면 한쪽에만 늘어난다.
 * 더한 것은 AI 열기·요청 보내기·직접 등록·제안 받아들이기/거절·설정·음성·일정 종류 만들기 같은, 기능 사용 화면에 없던 손짓이다.
 *
 * <p>{@code breakdownProps}는 상세에서 나눠 볼 속성이다. 서버가 정한다 — 아무 속성이나 열면 개수·길이 같은 값이 수백 칸으로 쪼개진다.
 * 서버 기록 항목은 나눌 속성이 없다.
 */
public record BehaviorFeature(
        String key, String group, String source, Optional<ServerFeature> server, List<String> breakdownProps) {

    private static final List<Added> ADDED = List.of(
            new Added("ai", "ai_opened"),
            new Added("ai", "import_submitted"),
            new Added("ai", "proposal_accepted"),
            new Added("ai", "proposal_rejected"),
            new Added("manual", "event_form_opened"),
            new Added("manual", "manual_event_created"),
            new Added("voice", "voice_capture_started"),
            new Added("category", "category_created"),
            new Added("event", "event_check_toggled"),
            new Added("event", "event_step_toggled"),
            new Added("event", "undo_used"),
            new Added("event", "location_opened"),
            new Added("tabs", "calendar_day_selected"),
            new Added("notification", "notification_opened"),
            new Added("settings", "settings_item_opened"),
            new Added("settings", "appearance_changed"),
            new Added("settings", "timezone_changed"));

    private static final Map<String, List<String>> BREAKDOWNS = Map.ofEntries(
            Map.entry("memo_saved", List.of("length_bucket")),
            Map.entry("share_link_created", List.of("role")),
            Map.entry("share_link_changed", List.of("field")),
            Map.entry("calendar_import_connected", List.of("provider", "result")),
            Map.entry("calendar_import_synced", List.of("provider", "result")),
            Map.entry("course_stops_added", List.of("via")),
            Map.entry("course_stop_edited", List.of("by")),
            Map.entry("course_map_opened", List.of("by")),
            Map.entry("course_view_changed", List.of("mode")),
            Map.entry("search_opened", List.of("from_tab", "layout")),
            Map.entry("search_used", List.of("from_tab")),
            Map.entry("widget_opened", List.of("target")),
            Map.entry("tab_viewed", List.of("tab", "via", "layout")),
            Map.entry("calendar_mode_changed", List.of("mode")),
            Map.entry("ai_opened", List.of("entry")),
            Map.entry("import_submitted", List.of("source")),
            Map.entry("proposal_accepted", List.of("surface", "kind")),
            Map.entry("proposal_rejected", List.of("kind")),
            Map.entry("event_form_opened", List.of("entry")),
            Map.entry("manual_event_created", List.of("entry", "category_type")),
            Map.entry("voice_capture_started", List.of("languages")),
            Map.entry("category_created", List.of("category_type")),
            Map.entry("event_check_toggled", List.of("category_type")),
            Map.entry("undo_used", List.of("action")),
            Map.entry("location_opened", List.of("target")),
            Map.entry("notification_opened", List.of("type")),
            Map.entry("settings_item_opened", List.of("item")),
            Map.entry("appearance_changed", List.of("theme")),
            Map.entry("timezone_changed", List.of("mode")));

    private static final List<BehaviorFeature> ALL = build();

    public BehaviorFeature {
        breakdownProps = List.copyOf(breakdownProps);
    }

    /** 기능 사용의 항목을 그 순서대로, 그 뒤에 더한 항목. */
    public static List<BehaviorFeature> all() {
        return ALL;
    }

    public static Optional<BehaviorFeature> find(String key) {
        return ALL.stream().filter(feature -> feature.key().equals(key)).findFirst();
    }

    private static List<BehaviorFeature> build() {
        List<BehaviorFeature> features = new ArrayList<>();
        for (GetFeatureUsage.Item item : GetFeatureUsage.items()) {
            features.add(
                    item.feature() == null
                            ? event(item.group(), item.event())
                            : new BehaviorFeature(
                                    item.feature().label(),
                                    item.group(),
                                    FeatureItem.SERVER,
                                    Optional.of(item.feature()),
                                    List.of()));
        }
        ADDED.forEach(added -> features.add(event(added.group(), added.event())));
        return List.copyOf(features);
    }

    private static BehaviorFeature event(String group, String event) {
        return new BehaviorFeature(
                event, group, FeatureItem.EVENT, Optional.empty(), BREAKDOWNS.getOrDefault(event, List.of()));
    }

    private record Added(String group, String event) {}
}
