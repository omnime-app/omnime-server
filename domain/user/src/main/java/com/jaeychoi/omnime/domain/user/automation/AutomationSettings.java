package com.jaeychoi.omnime.domain.user.automation;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 일정 자동화 설정. AI가 찾아낸 일정을 자동으로 반영할지 사용자 확인을 받을지를 결정한다.
 *
 * <p>{@code sourceOverrides}는 입력 출처별로 {@code defaultMode}를 재정의한다. 재정의가 없는 출처는
 * {@code defaultMode}를 따른다({@link #modeFor(InputSourceKey)}). 키가 열려 있어({@link InputSourceKey})
 * 새 연동 제공자가 늘어도 이 모듈은 바뀌지 않는다.
 */
public record AutomationSettings(
        UUID userId,
        AutomationMode defaultMode,
        Map<InputSourceKey, AutomationMode> sourceOverrides,
        double minimumConfidence) {

    public AutomationSettings {
        if (minimumConfidence < 0.0 || minimumConfidence > 1.0) {
            throw new InvalidMinimumConfidenceException(minimumConfidence);
        }
        sourceOverrides = sourceOverrides == null ? Map.of() : Map.copyOf(sourceOverrides);
    }

    /**
     * 기본값. 신뢰도 0.85, 기본 모드는 반자동(SEMI_AUTOMATIC)이다. <b>사용자가 스스로 보낸 입력은
     * 전부 확인(MANUAL)으로 재정의된 상태로 시작한다</b> — 오인식 위험이 크고, 보낸 사람이 그 자리에
     * 있어 확인을 받는 비용이 거의 없다.
     *
     * <p><b>목록을 손으로 적지 않고 enum에서 만든다.</b> 앞서 {@link DirectInputKind} 둘만 적어 두었을
     * 때 공유하기가 새로 생겼고, 같은 물음을 쓰는 다른 자리(알림 갈래를 가르는
     * {@code userSubmittedValues()})는 따라갔지만 여기는 그대로였다. 그 결과 공유로 들어온 것만
     * {@code defaultMode}로 떨어져 확인 없이 자동 반영됐다. 파생시켜 두면 입구가 하나 더 생겨도
     * 한쪽만 바뀌지 않는다.
     */
    public static AutomationSettings defaults(UUID userId) {
        Map<InputSourceKey, AutomationMode> userSubmitted = new HashMap<>();
        for (DirectInputKind kind : DirectInputKind.values()) {
            userSubmitted.put(InputSourceKey.direct(kind), AutomationMode.MANUAL);
        }
        for (AppOriginKind kind : AppOriginKind.values()) {
            userSubmitted.put(InputSourceKey.appOrigin(kind), AutomationMode.MANUAL);
        }
        return new AutomationSettings(userId, AutomationMode.SEMI_AUTOMATIC, userSubmitted, 0.85);
    }

    /**
     * 이 확신이 <b>이 조치를</b> 자동으로 반영해도 될 만큼인지.
     *
     * <p>비교를 술어로 꺼내 둔 이유는 읽는 곳이 둘이기 때문이다 — {@link AutomationPolicy}는 확인이
     * 필요한지를 정하고, 확인이 필요할 때 <b>왜</b>인지를 가리는 쪽은 따로 있다. 부등호를 두 번 쓰면
     * 한쪽만 고쳐졌을 때 "확인은 받는데 이유는 다른 것"이 된다.
     *
     * <p>조치를 함께 받는 이유는 <b>사용자가 정한 값이 하한이 아니라 시작점</b>이기 때문이다. 변경과
     * 취소는 틀렸을 때 잃는 것이 커서 설정을 낮춰 두었더라도 조치별 하한
     * ({@link ScheduleActionType#confidenceFloor()}) 아래로는 자동 반영하지 않는다. 반대로 설정이 그
     * 하한보다 높으면 사용자의 값을 그대로 쓴다 — 하한은 바닥을 받치는 것이지 천장이 아니다.
     */
    public boolean meetsMinimumConfidence(ScheduleActionType actionType, double confidence) {
        return confidence >= Math.max(minimumConfidence, actionType.confidenceFloor());
    }

    /** 주어진 입력 출처에 실제로 적용되는 모드. 재정의가 없으면 {@code defaultMode}를 따른다. */
    public AutomationMode modeFor(InputSourceKey sourceKey) {
        return sourceOverrides.getOrDefault(sourceKey, defaultMode);
    }

    /**
     * 준 필드만 바꾼 새 설정을 만든다. {@code sourceOverrides}는 준 키만 갱신하고, 값이 {@code null}인
     * 키는 재정의를 제거해 그 출처가 다시 {@code defaultMode}를 따르게 한다.
     */
    public AutomationSettings applying(AutomationSettingsUpdate update) {
        AutomationMode newDefaultMode = update.defaultMode() != null ? update.defaultMode() : defaultMode;
        double newMinimumConfidence =
                update.minimumConfidence() != null ? update.minimumConfidence() : minimumConfidence;

        Map<InputSourceKey, AutomationMode> newSourceOverrides = new HashMap<>(sourceOverrides);
        if (update.sourceOverrides() != null) {
            update.sourceOverrides().forEach((sourceKey, mode) -> {
                if (mode == null) {
                    newSourceOverrides.remove(sourceKey);
                } else {
                    newSourceOverrides.put(sourceKey, mode);
                }
            });
        }

        return new AutomationSettings(userId, newDefaultMode, newSourceOverrides, newMinimumConfidence);
    }
}
