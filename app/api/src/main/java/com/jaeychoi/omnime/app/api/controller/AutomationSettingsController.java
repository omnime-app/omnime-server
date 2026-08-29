package com.jaeychoi.omnime.app.api.controller;

import java.util.Map;
import java.util.UUID;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.domain.user.AutomationMode;
import com.jaeychoi.omnime.domain.user.AutomationSettings;
import com.jaeychoi.omnime.domain.user.AutomationSettingsUpdate;
import com.jaeychoi.omnime.domain.user.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.InputSourceKind;
import com.jaeychoi.omnime.domain.user.UpdateAutomationSettings;

@RestController
@RequestMapping("/v1/me/automation-settings")
public class AutomationSettingsController {

    private final GetAutomationSettings getAutomationSettings;
    private final UpdateAutomationSettings updateAutomationSettings;

    public AutomationSettingsController(
            GetAutomationSettings getAutomationSettings, UpdateAutomationSettings updateAutomationSettings) {
        this.getAutomationSettings = getAutomationSettings;
        this.updateAutomationSettings = updateAutomationSettings;
    }

    @GetMapping
    public AutomationSettingsResponse get(@AuthenticationPrincipal Jwt accessToken) {
        return AutomationSettingsResponse.from(getAutomationSettings.settingsFor(userIdOf(accessToken)));
    }

    @PatchMapping
    public AutomationSettingsResponse update(
            @AuthenticationPrincipal Jwt accessToken, @RequestBody AutomationSettingsPatchRequest request) {
        AutomationSettings updated = updateAutomationSettings.update(
                userIdOf(accessToken),
                new AutomationSettingsUpdate(
                        request.defaultMode(), request.sourceOverrides(), request.minimumConfidence()));
        return AutomationSettingsResponse.from(updated);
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

    /**
     * 준 필드만 바꾼다. {@code null}은 값 유지를 뜻한다. {@code sourceOverrides}는 준 키만 갱신하고,
     * 어떤 키의 값이 {@code null}이면 그 소스의 재정의를 제거해 기본 모드를 따르게 한다.
     */
    public record AutomationSettingsPatchRequest(
            AutomationMode defaultMode,
            Map<InputSourceKind, AutomationMode> sourceOverrides,
            Double minimumConfidence) {}

    public record AutomationSettingsResponse(
            AutomationMode defaultMode,
            Map<InputSourceKind, AutomationMode> sourceOverrides,
            double minimumConfidence) {

        static AutomationSettingsResponse from(AutomationSettings settings) {
            return new AutomationSettingsResponse(
                    settings.defaultMode(), settings.sourceOverrides(), settings.minimumConfidence());
        }
    }
}
