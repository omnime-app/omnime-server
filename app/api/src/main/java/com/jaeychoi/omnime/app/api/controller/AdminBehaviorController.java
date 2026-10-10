package com.jaeychoi.omnime.app.api.controller;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.AdminBehaviorApiSpec;
import com.jaeychoi.omnime.domain.admin.AdminRole;
import com.jaeychoi.omnime.domain.admin.AuthorizeAdminAccess;
import com.jaeychoi.omnime.domain.admin.behavior.AiSendFunnel;
import com.jaeychoi.omnime.domain.admin.behavior.GetAiSendFunnel;
import com.jaeychoi.omnime.domain.admin.behavior.GetOnboardingFunnel;
import com.jaeychoi.omnime.domain.admin.behavior.GetTeamFunnels;
import com.jaeychoi.omnime.domain.admin.behavior.OnboardingFunnel;
import com.jaeychoi.omnime.domain.admin.behavior.TeamFunnels;
import com.jaeychoi.omnime.domain.admin.feature.BehaviorFeatureDetail;
import com.jaeychoi.omnime.domain.admin.feature.BehaviorFeatures;
import com.jaeychoi.omnime.domain.admin.feature.GetBehaviorFeature;
import com.jaeychoi.omnime.domain.admin.feature.GetBehaviorFeatures;
import com.jaeychoi.omnime.domain.admin.metrics.EventFilter;
import com.jaeychoi.omnime.domain.admin.metrics.MetricWindow;
import com.jaeychoi.omnime.domain.admin.screentime.GetScreenTime;
import com.jaeychoi.omnime.domain.admin.screentime.ScreenTime;
import com.jaeychoi.omnime.domain.admin.settings.BehaviorSettings;
import com.jaeychoi.omnime.domain.admin.settings.GetBehaviorSettings;

import lombok.RequiredArgsConstructor;

/**
 * 사용 행동 조회 — 화면 머문 시간, 기능 선택, 설정 선택, 이탈 지점. 전부 읽기 전용이고 이미 쌓인 앱 이벤트와 서버 표를 모을 뿐이다.
 *
 * <p><b>처음부터 {@code VIEWER} 등급을 요구한다.</b> 요구하지 않는 것과 "읽기는 누구나"는 코드에서 구분되어야 등급을 늘리는 날 이
 * 자리를 빠뜨리지 않는다({@link AuthorizeAdminAccess}).
 *
 * <p>쿼리는 운영 지표({@link AdminMetricsController})와 같다 — 기간을 주지 않으면 최근 24시간, 시험 계정은 기본으로 뺀다. 앱 버전·기기는
 * 앱 이벤트에만 걸린다. 도메인 record를 그대로 응답으로 내보내는 것도 같다.
 */
@RequiredArgsConstructor
@RestController
@RequestMapping("/admin/v1/behavior")
public class AdminBehaviorController implements AdminBehaviorApiSpec {

    private final AuthorizeAdminAccess authorize;
    private final GetScreenTime getScreenTime;
    private final GetBehaviorFeatures getBehaviorFeatures;
    private final GetBehaviorFeature getBehaviorFeature;
    private final GetBehaviorSettings getBehaviorSettings;
    private final GetOnboardingFunnel getOnboardingFunnel;
    private final GetAiSendFunnel getAiSendFunnel;
    private final GetTeamFunnels getTeamFunnels;
    private final Clock clock;

    @Override
    @GetMapping("/screen-time")
    public ScreenTime screenTime(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getScreenTime.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/features")
    public BehaviorFeatures features(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getBehaviorFeatures.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/features/{key}")
    public BehaviorFeatureDetail feature(
            @AuthenticationPrincipal Jwt admin,
            @PathVariable String key,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getBehaviorFeature.of(key, window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/settings")
    public BehaviorSettings settings(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getBehaviorSettings.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/funnels/onboarding")
    public OnboardingFunnel onboardingFunnel(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getOnboardingFunnel.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/funnels/ai-send")
    public AiSendFunnel aiSendFunnel(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getAiSendFunnel.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    @Override
    @GetMapping("/funnels/team")
    public TeamFunnels teamFunnels(
            @AuthenticationPrincipal Jwt admin,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @RequestParam(required = false) String appVersion,
            @RequestParam(required = false) String deviceClass,
            @RequestParam(defaultValue = "true") boolean excludeTestUsers) {
        authorize.require(adminId(admin), AdminRole.VIEWER);
        return getTeamFunnels.of(window(from, to), filter(appVersion, deviceClass, excludeTestUsers));
    }

    private static UUID adminId(Jwt admin) {
        return UUID.fromString(admin.getSubject());
    }

    /** 운영 지표와 같다 — 1.10.0부터 이벤트를 새로 쌓았으므로 최소 버전 필터는 두지 않는다. */
    private static EventFilter filter(String appVersion, String deviceClass, boolean excludeTestUsers) {
        return EventFilter.of(appVersion, null, deviceClass, excludeTestUsers);
    }

    /** 운영 지표와 같다 — 둘 다 없으면 최근 24시간, 한쪽만 오면 나머지를 지금으로 채운다. */
    private MetricWindow window(Instant from, Instant to) {
        if (from == null && to == null) {
            return MetricWindow.lastDay(clock.instant());
        }
        return new MetricWindow(
                from == null ? clock.instant().minusSeconds(86400) : from, to == null ? clock.instant() : to);
    }
}
