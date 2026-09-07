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
import com.jaeychoi.omnime.app.api.config.OwnedConnectionChecker;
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
    private final OwnedConnectionChecker connections;

    @Override
    @GetMapping
    public AutomationSettingsResponse get(@AuthenticationPrincipal Jwt accessToken) {
        return AutomationSettingsResponse.from(getAutomationSettings.settingsFor(AuthenticatedUserId.of(accessToken)));
    }

    @Override
    @PatchMapping
    public AutomationSettingsResponse update(
            @AuthenticationPrincipal Jwt accessToken, @RequestBody AutomationSettingsPatchRequest request) {
        UUID userId = AuthenticatedUserId.of(accessToken);
        AutomationSettings updated = updateAutomationSettings.update(
                userId,
                new AutomationSettingsUpdate(
                        request.defaultMode(),
                        resolve(request.sourceOverrides()),
                        owned(userId, request.connectionOverrides()),
                        request.minimumConfidence()));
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
     * 연동 재정의가 가리키는 것이 이 사용자의 연동인지 본다. 남의 것이거나 없는 id면 404다 — 모르는
     * 키를 조용히 저장해 두면 사용자는 설정을 바꿨다고 믿지만 그 재정의는 어느 입력에도 걸리지 않는다.
     *
     * <p>값이 {@code null}인 항목은 재정의 <b>제거</b>를 뜻하므로 소유 검사를 건너뛴다. 이미 끊긴
     * 연동의 설정을 지우려는 요청이 404로 막히면 사용자가 그 줄을 치울 방법이 없다.
     */
    private Map<UUID, AutomationMode> owned(UUID userId, Map<UUID, AutomationMode> connectionOverrides) {
        if (connectionOverrides == null) {
            return null;
        }
        connectionOverrides.forEach((connectionId, mode) -> {
            if (mode != null) {
                connections.requireOwned(userId, connectionId);
            }
        });
        return connectionOverrides;
    }

    /**
     * 준 필드만 바꾼다. {@code null}은 값 유지를 뜻한다. {@code sourceOverrides}는 준 키만 갱신하고,
     * 어떤 키의 값이 {@code null}이면 그 출처의 재정의를 제거해 기본 모드를 따르게 한다.
     *
     * <p>출처 키는 열린 문자열이다. 대소문자와 공백은 무시하고 소문자로 정규화해서 받는다 — 새 연동
     * 제공자가 늘어도 서버가 목록을 데이터로 들고 있으면 그만이어야 하고, 그러려면 키가 enum이면 안 된다.
     */
    public record AutomationSettingsPatchRequest(
            AutomationMode defaultMode,
            Map<String, AutomationMode> sourceOverrides,
            /**
             * 연동 하나하나에 거는 재정의. 키는 연동 id다. 같은 제공자를 여럿 연동할 수 있어서
             * ("회사 Slack"과 "사이드 Slack") 제공자 키 하나로는 그 둘을 가를 수 없다.
             *
             * <p>값을 {@code null}로 보내면 그 연동의 재정의를 지워 다시 제공자 설정을 따르게 한다.
             */
            Map<UUID, AutomationMode> connectionOverrides,
            Double minimumConfidence) {}

    /** {@code sourceOverrides}의 키는 언제나 소문자다. 응답 순서는 두 재정의 모두 키 오름차순이다. */
    public record AutomationSettingsResponse(
            AutomationMode defaultMode,
            Map<String, AutomationMode> sourceOverrides,
            /** 연동 id별 재정의. 앱은 연동 목록과 이 값을 맞대어 줄마다 지금 설정을 그린다. */
            Map<UUID, AutomationMode> connectionOverrides,
            double minimumConfidence) {

        static AutomationSettingsResponse from(AutomationSettings settings) {
            Map<String, AutomationMode> overrides = settings.sourceOverrides().entrySet().stream()
                    .collect(Collectors.toMap(
                            entry -> entry.getKey().value(),
                            Map.Entry::getValue,
                            (first, second) -> first,
                            TreeMap::new));
            Map<UUID, AutomationMode> connectionOverrides = settings.connectionOverrides().entrySet().stream()
                    .collect(Collectors.toMap(
                            Map.Entry::getKey, Map.Entry::getValue, (first, second) -> first, TreeMap::new));
            return new AutomationSettingsResponse(
                    settings.defaultMode(), overrides, connectionOverrides, settings.minimumConfidence());
        }
    }
}
