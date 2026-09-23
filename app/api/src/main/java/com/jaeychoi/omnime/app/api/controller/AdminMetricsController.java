package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.Instant;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminMetricsApiSpec;
import com.jaeychoi.omnime.domain.admin.feature.FeatureActions;
import com.jaeychoi.omnime.domain.admin.feature.GetFeatureActions;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.Funnel;
import com.jaeychoi.omnime.domain.admin.metrics.FunnelMode;
import com.jaeychoi.omnime.domain.admin.metrics.GetFunnel;
import com.jaeychoi.omnime.domain.admin.metrics.GetInterpretationQuality;
import com.jaeychoi.omnime.domain.admin.metrics.GetOverviewMetrics;
import com.jaeychoi.omnime.domain.admin.metrics.GetScreeningMetrics;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQuality;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.metrics.OverviewMetrics;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetrics;
import com.jaeychoi.omnime.domain.admin.onboarding.GetOnboardingFunnel;
import com.jaeychoi.omnime.domain.admin.onboarding.OnboardingFunnel;
import com.jaeychoi.omnime.domain.admin.usage.GetImportOutcomes;
import com.jaeychoi.omnime.domain.admin.usage.GetRetention;
import com.jaeychoi.omnime.domain.admin.usage.GetTabActions;
import com.jaeychoi.omnime.domain.admin.usage.GetTabUsage;
import com.jaeychoi.omnime.domain.admin.usage.GetUsage;
import com.jaeychoi.omnime.domain.admin.usage.ImportOutcomes;
import com.jaeychoi.omnime.domain.admin.usage.Retention;
import com.jaeychoi.omnime.domain.admin.usage.TabActions;
import com.jaeychoi.omnime.domain.admin.usage.TabUsage;
import com.jaeychoi.omnime.domain.admin.usage.Usage;

import lombok.RequiredArgsConstructor;

/**
 * 운영 지표 조회. 전부 읽기 전용이고 {@code aud=admin} 세션을 요구한다.
 *
 * <p><b>기간은 클라이언트가 정해 보낸다.</b> 서버가 "오늘"을 정하면 운영자의 시간대와 어긋나
 * 자정 근처에서 하루가 밀린다. 값을 주지 않으면 최근 24시간이다.
 *
 * <p>도메인 record를 그대로 응답으로 내보낸다. 여기서 한 겹 더 감싸면 필드 이름만 같은 타입이
 * 하나 더 생기고, 지표 하나를 더할 때마다 두 곳을 고쳐야 한다 — 이 응답에는 감출 것도,
 * 이름을 바꿀 것도 없다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1")
public class AdminMetricsController implements AdminMetricsApiSpec {

    private final GetOverviewMetrics getOverviewMetrics;
    private final GetFunnel getFunnel;
    private final GetOnboardingFunnel getOnboardingFunnel;
    private final GetInterpretationQuality getInterpretationQuality;
    private final GetScreeningMetrics getScreeningMetrics;
    private final GetUsage getUsage;
    private final GetRetention getRetention;
    private final GetTabUsage getTabUsage;
    private final GetTabActions getTabActions;
    private final GetFeatureActions getFeatureActions;
    private final GetImportOutcomes getImportOutcomes;
    private final Clock clock;

    @Override
    @GetMapping("/overview")
    public OverviewMetrics overview(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return getOverviewMetrics.of(window(from, to));
    }

    @Override
    @GetMapping("/interpretation/quality")
    public InterpretationQuality interpretationQuality(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return getInterpretationQuality.of(window(from, to));
    }

    @Override
    @GetMapping("/events/funnel")
    public Funnel funnel(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String minAppVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "false") boolean excludeTestUsers) {
        return getFunnel.of(
                window(from, to),
                FunnelMode.parse(mode),
                EventFilter.of(appVersion, minAppVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/events/onboarding-funnel")
    public OnboardingFunnel onboardingFunnel(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String mode,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String minAppVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "false") boolean excludeTestUsers) {
        return getOnboardingFunnel.of(
                window(from, to),
                FunnelMode.parse(mode),
                EventFilter.of(appVersion, minAppVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/screening")
    public ScreeningMetrics screening(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        return getScreeningMetrics.of(window(from, to));
    }

    @Override
    @GetMapping("/usage/active-users")
    public Usage activeUsers(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "false") boolean excludeTestUsers) {
        return getUsage.of(window(from, to), excludeTestUsers);
    }

    @Override
    @GetMapping("/usage/retention")
    public Retention retention(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "false") boolean excludeTestUsers) {
        return getRetention.of(window(from, to), excludeTestUsers);
    }

    @Override
    @GetMapping("/events/tabs")
    public TabUsage tabUsage(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String minAppVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "false") boolean excludeTestUsers) {
        return getTabUsage.of(
                window(from, to), EventFilter.of(appVersion, minAppVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/events/tab-actions")
    public TabActions tabActions(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String minAppVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "false") boolean excludeTestUsers) {
        return getTabActions.of(
                window(from, to), EventFilter.of(appVersion, minAppVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/events/feature-actions")
    public FeatureActions featureActions(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String minAppVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "false") boolean excludeTestUsers) {
        return getFeatureActions.of(
                window(from, to), EventFilter.of(appVersion, minAppVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/imports/outcomes")
    public ImportOutcomes importOutcomes(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String minAppVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "false") boolean excludeTestUsers) {
        return getImportOutcomes.of(
                window(from, to), EventFilter.of(appVersion, minAppVersion, deviceClass, excludeTestUsers));
    }

    private MetricWindow window(Instant from, Instant to) {
        if (from == null && to == null) {
            return MetricWindow.lastDay(clock.instant());
        }
        // 한쪽만 온 요청은 나머지를 지금으로 채운다. 둘 다 요구하면 "최근 한 시간"을 보려는
        // 흔한 요청이 매번 두 값을 계산하게 만든다.
        return new MetricWindow(
                from == null ? clock.instant().minusSeconds(86400) : from, to == null ? clock.instant() : to);
    }
}
