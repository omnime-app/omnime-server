package com.jaeychoi.omnime.domain.user.automation;

import java.util.Map;

/**
 * 자동화 설정 부분 변경 요청. {@code null} 필드는 값을 그대로 둔다는 뜻이다.
 *
 * <p>{@code sourceOverrides}는 준 키만 갱신한다. 자체가 {@code null}이면 재정의를 건드리지 않고,
 * 특정 키의 값이 {@code null}이면 그 출처의 재정의를 제거해 기본 모드를 따르게 한다.
 */
public record AutomationSettingsUpdate(
        AutomationMode defaultMode, Map<InputSourceKey, AutomationMode> sourceOverrides, Double minimumConfidence) {}
