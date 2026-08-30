package com.jaeychoi.omnime.app.api.controller;

import java.util.HashMap;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.jaeychoi.omnime.app.api.config.KnownInputSourceKeys;
import com.jaeychoi.omnime.app.api.controller.spec.AutomationSettingsApiSpec;
import com.jaeychoi.omnime.domain.user.automation.AutomationMode;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.AutomationSettingsUpdate;
import com.jaeychoi.omnime.domain.user.automation.GetAutomationSettings;
import com.jaeychoi.omnime.domain.user.automation.InputSourceKey;
import com.jaeychoi.omnime.domain.user.automation.UpdateAutomationSettings;

import lombok.RequiredArgsConstructor;

@RequiredArgsConstructor
@RestController
@RequestMapping("/v1/me/automation-settings")
public class AutomationSettingsController implements AutomationSettingsApiSpec {

    private final GetAutomationSettings getAutomationSettings;
    private final UpdateAutomationSettings updateAutomationSettings;
    private final KnownInputSourceKeys inputSourceKeys;

    @Override
    @GetMapping
    public AutomationSettingsResponse get(@AuthenticationPrincipal Jwt accessToken) {
        return AutomationSettingsResponse.from(getAutomationSettings.settingsFor(userIdOf(accessToken)));
    }

    @Override
    @PatchMapping
    public AutomationSettingsResponse update(
            @AuthenticationPrincipal Jwt accessToken, @RequestBody AutomationSettingsPatchRequest request) {
        AutomationSettings updated = updateAutomationSettings.update(
                userIdOf(accessToken),
                new AutomationSettingsUpdate(
                        request.defaultMode(), resolve(request.sourceOverrides()), request.minimumConfidence()));
        return AutomationSettingsResponse.from(updated);
    }

    /**
     * 들어온 출처 키를 실재하는 키로 옮긴다. 모르는 키는 400이다 — 오타를 조용히 저장해 두면 사용자는
     * 설정을 바꿨다고 믿지만 아무 일도 일어나지 않는다.
     *
     * <p>값이 {@code null}인 항목은 재정의 제거를 뜻하므로 그대로 남긴다. 그래서 {@code Map.of}가 아니라
     * {@link HashMap}이다.
     */
    private Map<InputSourceKey, AutomationMode> resolve(Map<String, AutomationMode> sourceOverrides) {
        if (sourceOverrides == null) {
            return null;
        }
        Map<InputSourceKey, AutomationMode> resolved = new HashMap<>();
        sourceOverrides.forEach((key, mode) -> resolved.put(inputSourceKeys.resolve(key), mode));
        return resolved;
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
     * 어떤 키의 값이 {@code null}이면 그 출처의 재정의를 제거해 기본 모드를 따르게 한다.
     *
     * <p>출처 키는 열린 문자열이다. 대소문자와 공백은 무시하고 소문자로 정규화해서 받는다 — 새 연동
     * 제공자가 늘어도 서버가 목록을 데이터로 들고 있으면 그만이어야 하고, 그러려면 키가 enum이면 안 된다.
     */
    public record AutomationSettingsPatchRequest(
            AutomationMode defaultMode, Map<String, AutomationMode> sourceOverrides, Double minimumConfidence) {}

    /** {@code sourceOverrides}의 키는 언제나 소문자다. 응답 순서는 키 오름차순으로 고정한다. */
    public record AutomationSettingsResponse(
            AutomationMode defaultMode, Map<String, AutomationMode> sourceOverrides, double minimumConfidence) {

        static AutomationSettingsResponse from(AutomationSettings settings) {
            Map<String, AutomationMode> overrides = settings.sourceOverrides().entrySet().stream()
                    .collect(Collectors.toMap(
                            entry -> entry.getKey().value(),
                            Map.Entry::getValue,
                            (first, second) -> first,
                            TreeMap::new));
            return new AutomationSettingsResponse(settings.defaultMode(), overrides, settings.minimumConfidence());
        }
    }
}
