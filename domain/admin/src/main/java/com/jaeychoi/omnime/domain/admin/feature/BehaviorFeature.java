package com.jaeychoi.omnime.domain.admin.feature;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;

import com.jaeychoi.omnime.domain.admin.catalog.CatalogEvent;
import com.jaeychoi.omnime.domain.admin.catalog.CatalogProperty;
import com.jaeychoi.omnime.domain.admin.catalog.EventCatalog;

/**
 * 사용 행동 › 기능 선택의 항목 하나. {@code key}는 앱 이벤트 이름이거나({@code source = event}) 서버 기록 항목의 이름이다
 * ({@code source = server}, {@link ServerFeature}). 둘은 이름이 겹치지 않는다.
 *
 * <p><b>항목은 기능 사용({@link GetFeatureUsage})의 것을 그대로 잇고, 그 뒤에 카탈로그({@link EventCatalog})의 나머지 이벤트를 카탈로그
 * 차례로 더한다.</b> 이벤트 목록을 여기서 따로 들지 않는다 — 새 이벤트는 카탈로그에 한 줄을 더하면 이 화면에도 나온다(2026-11-02 앱
 * 이벤트 전면 수정). 묶음은 카탈로그의 묶음이다.
 *
 * <p>{@code breakdownProps}는 상세에서 나눠 볼 속성이다 — 카탈로그에 적힌 속성 가운데 나눌 수 있는 것({@code string}·{@code bool})만이다.
 * 개수·길이 같은 {@code int}는 값마다 한 칸이 생겨 열지 않는다. 서버 기록 항목은 나눌 속성이 없다.
 */
public record BehaviorFeature(
        String key, String group, String source, Optional<ServerFeature> server, List<String> breakdownProps) {

    private static final List<BehaviorFeature> ALL = build(EventCatalog.bundled());

    public BehaviorFeature {
        breakdownProps = List.copyOf(breakdownProps);
    }

    /** 기능 사용의 항목을 그 순서대로, 그 뒤에 카탈로그의 나머지 이벤트. */
    public static List<BehaviorFeature> all() {
        return ALL;
    }

    public static Optional<BehaviorFeature> find(String key) {
        return ALL.stream().filter(feature -> feature.key().equals(key)).findFirst();
    }

    static List<BehaviorFeature> build(EventCatalog catalog) {
        List<BehaviorFeature> features = new ArrayList<>();
        Set<String> listed = new HashSet<>();
        for (GetFeatureUsage.Item item : GetFeatureUsage.items()) {
            if (item.feature() == null) {
                features.add(event(item.group(), item.event(), catalog));
                listed.add(item.event());
            } else {
                features.add(new BehaviorFeature(
                        item.feature().label(),
                        item.group(),
                        FeatureItem.SERVER,
                        Optional.of(item.feature()),
                        List.of()));
            }
        }
        for (CatalogEvent event : catalog.events()) {
            if (listed.add(event.name())) {
                features.add(event(event.group(), event.name(), catalog));
            }
        }
        return List.copyOf(features);
    }

    private static BehaviorFeature event(String group, String name, EventCatalog catalog) {
        List<String> breakdowns = catalog.find(name).stream()
                .flatMap(event -> event.properties().stream())
                .filter(CatalogProperty::breakable)
                .map(CatalogProperty::name)
                .toList();
        return new BehaviorFeature(name, group, FeatureItem.EVENT, Optional.empty(), breakdowns);
    }
}
