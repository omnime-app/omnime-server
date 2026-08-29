package com.jaeychoi.omnime.domain.user;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;

/**
 * 일정 자동화 설정. AI가 찾아낸 일정을 자동으로 반영할지 사용자 확인을 받을지를 결정한다.
 *
 * <p>{@code sourceOverrides}는 입력 소스별로 {@code defaultMode}를 재정의한다. 재정의가 없는 소스는
 * {@code defaultMode}를 따른다({@link #modeFor(InputSourceKind)}).
 */
public record AutomationSettings(
        UUID userId,
        AutomationMode defaultMode,
        Map<InputSourceKind, AutomationMode> sourceOverrides,
        double minimumConfidence) {

    public AutomationSettings {
        if (minimumConfidence < 0.0 || minimumConfidence > 1.0) {
            throw new InvalidMinimumConfidenceException(minimumConfidence);
        }
        sourceOverrides = sourceOverrides == null ? Map.of() : Map.copyOf(sourceOverrides);
    }

    /**
     * 기본값. 신뢰도 0.85, 기본 모드는 반자동(SEMI_AUTOMATIC)이다. 직접 입력 소스(IMAGE/TEXT/AUDIO)는
     * 오인식 위험이 커서 전부 확인(MANUAL)으로 재정의된 상태로 시작한다.
     */
    public static AutomationSettings defaults(UUID userId) {
        return new AutomationSettings(
                userId,
                AutomationMode.SEMI_AUTOMATIC,
                Map.of(
                        InputSourceKind.IMAGE, AutomationMode.MANUAL,
                        InputSourceKind.TEXT, AutomationMode.MANUAL,
                        InputSourceKind.AUDIO, AutomationMode.MANUAL),
                0.85);
    }

    /** 주어진 입력 소스에 실제로 적용되는 모드. 재정의가 없으면 {@code defaultMode}를 따른다. */
    public AutomationMode modeFor(InputSourceKind sourceKind) {
        return sourceOverrides.getOrDefault(sourceKind, defaultMode);
    }

    /**
     * 준 필드만 바꾼 새 설정을 만든다. {@code sourceOverrides}는 준 키만 갱신하고, 값이 {@code null}인
     * 키는 재정의를 제거해 그 소스가 다시 {@code defaultMode}를 따르게 한다.
     */
    public AutomationSettings applying(AutomationSettingsUpdate update) {
        AutomationMode newDefaultMode = update.defaultMode() != null ? update.defaultMode() : defaultMode;
        double newMinimumConfidence =
                update.minimumConfidence() != null ? update.minimumConfidence() : minimumConfidence;

        Map<InputSourceKind, AutomationMode> newSourceOverrides = new EnumMap<>(InputSourceKind.class);
        newSourceOverrides.putAll(sourceOverrides);
        if (update.sourceOverrides() != null) {
            update.sourceOverrides().forEach((sourceKind, mode) -> {
                if (mode == null) {
                    newSourceOverrides.remove(sourceKind);
                } else {
                    newSourceOverrides.put(sourceKind, mode);
                }
            });
        }

        return new AutomationSettings(userId, newDefaultMode, newSourceOverrides, newMinimumConfidence);
    }
}
