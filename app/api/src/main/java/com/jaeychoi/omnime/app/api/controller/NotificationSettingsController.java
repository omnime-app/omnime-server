package com.jaeychoi.omnime.app.api.controller;

import java.time.Instant;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.user.GetNotificationSettings;
import com.jaeychoi.omnime.domain.user.NotificationSettings;
import com.jaeychoi.omnime.domain.user.NotificationSettingsUpdate;
import com.jaeychoi.omnime.domain.user.UpdateNotificationSettings;

@RestController
@RequestMapping("/v1/me/notification-settings")
public class NotificationSettingsController {

    private final GetNotificationSettings getNotificationSettings;
    private final UpdateNotificationSettings updateNotificationSettings;

    public NotificationSettingsController(
            GetNotificationSettings getNotificationSettings, UpdateNotificationSettings updateNotificationSettings) {
        this.getNotificationSettings = getNotificationSettings;
        this.updateNotificationSettings = updateNotificationSettings;
    }

    @GetMapping
    public NotificationSettingsResponse get(@AuthenticationPrincipal Jwt accessToken) {
        return NotificationSettingsResponse.from(getNotificationSettings.settingsFor(userIdOf(accessToken)));
    }

    @PatchMapping
    public NotificationSettingsResponse update(
            @AuthenticationPrincipal Jwt accessToken, @RequestBody NotificationSettingsPatchRequest request) {
        NotificationSettings updated = updateNotificationSettings.update(
                userIdOf(accessToken),
                new NotificationSettingsUpdate(
                        request.scheduleReminderEnabled(), request.aiSuggestionEnabled(), request.marketingEnabled()));
        return NotificationSettingsResponse.from(updated);
    }

    /**
     * 액세스 토큰의 {@code sub}은 우리가 넣은 사용자 UUID다. {@code MeController}와 같은 방식으로 읽는다.
     */
    private static UUID userIdOf(Jwt accessToken) {
        try {
            return UUID.fromString(accessToken.getSubject());
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("Access token subject is not a user id", e);
        }
    }

    /** 준 필드만 바꾼다. {@code null}은 값 유지를 뜻한다. */
    public record NotificationSettingsPatchRequest(
            Boolean scheduleReminderEnabled, Boolean aiSuggestionEnabled, Boolean marketingEnabled) {}

    public record NotificationSettingsResponse(
            boolean scheduleReminderEnabled,
            boolean aiSuggestionEnabled,
            boolean marketingEnabled,
            Instant marketingAgreedAt) {

        static NotificationSettingsResponse from(NotificationSettings settings) {
            return new NotificationSettingsResponse(
                    settings.scheduleReminderEnabled(),
                    settings.aiSuggestionEnabled(),
                    settings.marketingEnabled(),
                    settings.marketingAgreedAt());
        }
    }
}
