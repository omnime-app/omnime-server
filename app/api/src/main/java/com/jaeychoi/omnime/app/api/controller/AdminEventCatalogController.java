package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.Instant;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminEventCatalogApiSpec;
import com.jaeychoi.omnime.domain.admin.catalog.EventCatalogListing;
import com.jaeychoi.omnime.domain.admin.catalog.EventExploration;
import com.jaeychoi.omnime.domain.admin.catalog.ExploreEvent;
import com.jaeychoi.omnime.domain.admin.catalog.GetEventCatalog;
import com.jaeychoi.omnime.domain.admin.catalog.GetUnclassifiedEvents;
import com.jaeychoi.omnime.domain.admin.catalog.UnclassifiedEvents;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;

import lombok.RequiredArgsConstructor;

/**
 * 이벤트 카탈로그와 이벤트 탐색. 전부 읽기 전용이다.
 *
 * <p><b>{@code VIEWER} 등급을 요구한다</b> — {@link AdminRoleInterceptor}의 기본값이다.
 *
 * <p>기간·필터는 사용 행동({@link AdminBehaviorController})과 같다 — 주지 않으면 최근 24시간, 최대 92일, 시험 계정은 기본으로 뺀다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/events")
public class AdminEventCatalogController implements AdminEventCatalogApiSpec {

    private final GetEventCatalog getEventCatalog;
    private final ExploreEvent exploreEvent;
    private final GetUnclassifiedEvents getUnclassifiedEvents;
    private final Clock clock;

    @Override
    @GetMapping("/catalog")
    public EventCatalogListing catalog() {
        return getEventCatalog.get();
    }

    @Override
    @GetMapping("/explore")
    public EventExploration explore(
            @RequestParam String name,
            @RequestParam(required = false) String breakdown,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        return exploreEvent.of(
                name, breakdown, window(from, to), EventFilter.of(appVersion, null, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/unclassified")
    public UnclassifiedEvents unclassified(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        return getUnclassifiedEvents.of(
                window(from, to), EventFilter.of(appVersion, null, deviceClass, excludeTestUsers));
    }

    /** 사용 행동과 같다 — 둘 다 없으면 최근 24시간, 한쪽만 오면 나머지를 지금으로 채운다. */
    private MetricWindow window(Instant from, Instant to) {
        if (from == null && to == null) {
            return MetricWindow.lastDay(clock.instant());
        }
        return new MetricWindow(
                from == null ? clock.instant().minusSeconds(86400) : from, to == null ? clock.instant() : to);
    }
}
