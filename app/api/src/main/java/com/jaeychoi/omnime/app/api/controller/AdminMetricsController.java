package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminMetricsApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.cost.AiCost;
import com.jaeychoi.omnime.domain.admin.cost.GetAiCost;
import com.jaeychoi.omnime.domain.admin.feature.FeatureUsage;
import com.jaeychoi.omnime.domain.admin.feature.GetFeatureUsage;
import com.jaeychoi.omnime.domain.admin.growth.Activation;
import com.jaeychoi.omnime.domain.admin.growth.GetActivation;
import com.jaeychoi.omnime.domain.admin.home.GetHome;
import com.jaeychoi.omnime.domain.admin.home.Home;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.GetInterpretationQuality;
import com.jaeychoi.omnime.domain.admin.metrics.GetScreeningMetrics;
import com.jaeychoi.omnime.domain.admin.metrics.InterpretationQuality;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.metrics.ScreeningMetrics;
import com.jaeychoi.omnime.domain.admin.registration.AiRegistrations;
import com.jaeychoi.omnime.domain.admin.registration.GetAiRegistrations;
import com.jaeychoi.omnime.domain.admin.registration.GetManualRegistrations;
import com.jaeychoi.omnime.domain.admin.registration.ManualRegistrations;
import com.jaeychoi.omnime.domain.admin.registration.RegistrationCounting;
import com.jaeychoi.omnime.domain.admin.usage.GetRetention;
import com.jaeychoi.omnime.domain.admin.usage.GetUsage;
import com.jaeychoi.omnime.domain.admin.usage.Retention;
import com.jaeychoi.omnime.domain.admin.usage.Usage;

import lombok.RequiredArgsConstructor;

/**
 * 운영 지표 조회. 전부 읽기 전용이고 {@code aud=admin} 세션과 {@code VIEWER} 등급을 요구한다.
 *
 * <p><b>세션만으로는 열리지 않는다</b>(2026-11-01). 등급을 보지 않던 동안 정지된 관리자도 남은 세션으로 지표를 봤다.
 * 사용 행동({@link AdminBehaviorController})과 같은 자리에서 막는다.
 *
 * <p><b>기간은 클라이언트가 정해 보낸다.</b> 서버가 "오늘"을 정하면 운영자의 시간대와 어긋나
 * 자정 근처에서 하루가 밀린다. 값을 주지 않으면 최근 24시간이다.
 *
 * <p><b>시험 계정은 기본으로 뺀다</b>(2026-09-29 새 어드민). 내부 계정의 시험이 첫 사용자 몇 명의 숫자를 덮는다.
 *
 * <p>도메인 record를 그대로 응답으로 내보낸다. 여기서 한 겹 더 감싸면 필드 이름만 같은 타입이
 * 하나 더 생기고, 지표 하나를 더할 때마다 두 곳을 고쳐야 한다 — 이 응답에는 감출 것도,
 * 이름을 바꿀 것도 없다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1")
public class AdminMetricsController implements AdminMetricsApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final GetHome getHome;
    private final GetAiRegistrations getAiRegistrations;
    private final GetManualRegistrations getManualRegistrations;
    private final GetActivation getActivation;
    private final GetUsage getUsage;
    private final GetRetention getRetention;
    private final GetAiCost getAiCost;
    private final GetInterpretationQuality getInterpretationQuality;
    private final GetScreeningMetrics getScreeningMetrics;
    private final GetFeatureUsage getFeatureUsage;
    private final Clock clock;

    @Override
    @GetMapping("/home")
    public Home home(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant monthFrom,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getHome.of(window(from, to), monthFrom, filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/registrations/ai")
    public AiRegistrations aiRegistrations(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String window,
            @RequestParam(required = false) String entry,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getAiRegistrations.of(
                window(from, to),
                RegistrationCounting.parse(window),
                entry,
                filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/registrations/manual")
    public ManualRegistrations manualRegistrations(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getManualRegistrations.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/growth/activation")
    public Activation activation(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getActivation.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/usage/active-users")
    public Usage activeUsers(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getUsage.of(window(from, to), excludeTestUsers);
    }

    @Override
    @GetMapping("/usage/retention")
    public Retention retention(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getRetention.of(window(from, to), excludeTestUsers);
    }

    @Override
    @GetMapping("/ai/cost")
    public AiCost aiCost(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getAiCost.of(window(from, to), excludeTestUsers);
    }

    @Override
    @GetMapping("/interpretation/quality")
    public InterpretationQuality interpretationQuality(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getInterpretationQuality.of(window(from, to));
    }

    @Override
    @GetMapping("/screening")
    public ScreeningMetrics screening(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getScreeningMetrics.of(window(from, to));
    }

    @Override
    @GetMapping("/features")
    public FeatureUsage features(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getFeatureUsage.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /** 1.10.0부터 이벤트를 새로 쌓았으므로(2026-09-29) 최소 버전 필터는 두지 않는다. */
    private static EventFilter filter(String appVersion, String deviceClass, boolean excludeTestUsers) {
        return EventFilter.of(appVersion, null, deviceClass, excludeTestUsers);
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
