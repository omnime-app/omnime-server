package com.jaeychoi.omnime.domain.user.automation;

import java.util.Map;
import java.util.UUID;

/**
 * 자동화 설정 부분 변경 요청. {@code null} 필드는 값을 그대로 둔다는 뜻이다.
 *
 * <p>{@code sourceOverrides}는 준 키만 갱신한다. 자체가 {@code null}이면 재정의를 건드리지 않고,
 * 특정 키의 값이 {@code null}이면 그 출처의 재정의를 제거해 기본 모드를 따르게 한다.
 *
 * <p>{@code connectionOverrides}도 같은 규칙이고 키가 연동 id다. <b>둘을 한 칸으로 합치지 않는 이유는
 * 가리키는 것이 다르기 때문이다</b> — 앞은 "Slack에서 오는 것 전부"이고 뒤는 "이 워크스페이스에서
 * 오는 것"이다. 값을 {@code null}로 보내 재정의를 지우면 그 연동은 다시 제 제공자의 설정을 따른다.
 */
public record AutomationSettingsUpdate(
        AutomationMode defaultMode,
        Map<InputSourceKey, AutomationMode> sourceOverrides,
        Map<UUID, AutomationMode> connectionOverrides,
        Double minimumConfidence) {

    /** 연동별 재정의를 건드리지 않는 변경. 그것을 모르는 기존 호출부가 그대로 컴파일된다. */
    public AutomationSettingsUpdate(
            AutomationMode defaultMode, Map<InputSourceKey, AutomationMode> sourceOverrides, Double minimumConfidence) {
        this(defaultMode, sourceOverrides, null, minimumConfidence);
    }
}
