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
     * 기본값. 신뢰도 0.85, 기본 모드는 <b>확인(MANUAL)</b>, 출처별 재정의는 없다.
     *
     * <p>2026-09-28에 자동을 기본으로 했다가 2026-09-29에 다시 확인으로 돌렸다(사용자 결정). 새 온보딩이
     * "확인만 하면 캘린더에 쏙"이라고 말한다 — AI가 찾은 것은 먼저 카드로 보이고, 넣기를 눌러야 들어간다.
     * 자동은 사용자가 설정에서 고른다.
     *
     * <p><b>이미 저장된 설정은 옮기지 않는다.</b> 저장된 행이 없는 사람(처음 읽는 사람)만 이 값을 받는다 —
     * 쓰던 사람의 모드를 배포 한 번으로 바꾸면 어제까지 자동으로 들어오던 일정이 오늘부터 멈춘다.
     *
     * <p>재정의를 미리 깔아 두지 않는 이유는 모드가 이름대로 동작해야 하기 때문이다. 앞서 직접
     * 입력(text/image)을 MANUAL로 고정해 두었는데, 그러면 사용자가 완전자동을 골라도 자기가 넣은
     * 사진과 글은 계속 확인을 받았다 — 고른 것과 일어나는 일이 달랐고, 그 예외는 화면 어디에도
     * 적혀 있지 않았다.
     *
     * <p>오인식을 막는 일은 {@link #meetsMinimumConfidence}가 이미 하고 있다. 신뢰도가 문턱에
     * 못 미치면 자동 모드에서도 확인을 받으므로, 그 위에 출처를 하나 더 고정해 두는 것은 같은 일을
     * 두 번 하면서 모드의 뜻만 흐리는 것이다.
     *
     * <p>재정의는 사용자가 출처마다 따로 두고 싶을 때 <b>스스로</b> 만든다.
     */
    public static AutomationSettings defaults(UUID userId) {
        return new AutomationSettings(userId, AutomationMode.MANUAL, Map.of(), 0.85);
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

    /**
     * 주어진 입력 출처에 실제로 적용되는 모드. 재정의가 없으면 {@code defaultMode}를 따른다.
     *
     * <p>메신저 연동의 반영 방식은 여기 없다 — 연동이 모임에 붙으며(2026-10-05) 연동 줄이 제 반영 방식을 든다. 여기 남은 것은
     * 공유·사진·말로 넣기에 쓰는 내 기본 반영 방식과 출처별 재정의다.
     */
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
