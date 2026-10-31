package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.controller.spec.NotificationSettingsApiSpec;
import com.jaeychoi.omnime.domain.user.notification.GetNotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettings;
import com.jaeychoi.omnime.domain.user.notification.NotificationSettingsUpdate;
import com.jaeychoi.omnime.domain.user.notification.UpdateNotificationSettings;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/me/notification-settings")
public class NotificationSettingsController implements NotificationSettingsApiSpec {

    private final GetNotificationSettings getNotificationSettings;
    private final UpdateNotificationSettings updateNotificationSettings;

    @Override
    @GetMapping
    public NotificationSettingsResponse get(@AuthenticationPrincipal Jwt accessToken) {
        return NotificationSettingsResponse.from(
                getNotificationSettings.settingsFor(AuthenticatedUserId.of(accessToken)));
    }

    @Override
    @PatchMapping
    public NotificationSettingsResponse update(
            @AuthenticationPrincipal Jwt accessToken, @RequestBody NotificationSettingsPatchRequest request) {
        NotificationSettings updated = updateNotificationSettings.update(
                AuthenticatedUserId.of(accessToken),
                new NotificationSettingsUpdate(
                        request.pushEnabled(),
                        request.requestedAnalysisEnabled(),
                        request.eventReminderEnabled(),
                        request.heldRequestEnabled(),
                        request.marketingPushEnabled(),
                        request.marketingEnabled(),
                        request.sharedChallengeEnabled(),
                        request.teamEnabled(),
                        request.shiftOvertimeAskEnabled()));
        return NotificationSettingsResponse.from(updated);
    }

    /**
     * 준 필드만 바꾼다. {@code null}은 값 유지를 뜻한다. 마케팅은 켜고 끄겠다는 의사만 받는다 — 동의
     * 시각은 서버가 찍는다.
     */
    public record NotificationSettingsPatchRequest(
            Boolean pushEnabled,
            Boolean requestedAnalysisEnabled,
            Boolean eventReminderEnabled,
            Boolean heldRequestEnabled,
            Boolean marketingPushEnabled,
            Boolean marketingEnabled,
            Boolean sharedChallengeEnabled,
            Boolean teamEnabled,
            Boolean shiftOvertimeAskEnabled) {}

    /** 마케팅 수신 여부는 {@code marketingAgreedAt}이 있는지로 정해진다. 같은 사실을 두 번 내려보내지 않는다. */
    public record NotificationSettingsResponse(
            boolean pushEnabled,
            boolean requestedAnalysisEnabled,
            boolean eventReminderEnabled,
            boolean heldRequestEnabled,
            boolean marketingPushEnabled,
            Instant marketingAgreedAt,
            boolean sharedChallengeEnabled,
            boolean teamEnabled,
            boolean shiftOvertimeAskEnabled) {

        static NotificationSettingsResponse from(NotificationSettings settings) {
            return new NotificationSettingsResponse(
                    settings.pushEnabled(),
                    settings.requestedAnalysisEnabled(),
                    settings.eventReminderEnabled(),
                    settings.heldRequestEnabled(),
                    settings.marketingPushEnabled(),
                    settings.marketingAgreedAt(),
                    settings.sharedChallengeEnabled(),
                    settings.teamEnabled(),
                    settings.shiftOvertimeAskEnabled());
        }
    }
}
