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
        Map<UUID, AutomationMode> connectionOverrides,
        double minimumConfidence) {

    public AutomationSettings {
        if (minimumConfidence < 0.0 || minimumConfidence > 1.0) {
            throw new InvalidMinimumConfidenceException(minimumConfidence);
        }
        sourceOverrides = sourceOverrides == null ? Map.of() : Map.copyOf(sourceOverrides);
        connectionOverrides = connectionOverrides == null ? Map.of() : Map.copyOf(connectionOverrides);
    }

    /** 연동별 재정의 없이 만드는 설정. 그것을 모르는 기존 생성부가 그대로 컴파일된다. */
    public AutomationSettings(
            UUID userId,
            AutomationMode defaultMode,
            Map<InputSourceKey, AutomationMode> sourceOverrides,
            double minimumConfidence) {
        this(userId, defaultMode, sourceOverrides, Map.of(), minimumConfidence);
    }

    /**
     * 기본값. 신뢰도 0.85, 기본 모드는 <b>자동(AUTOMATIC)</b>, 출처별 재정의는 없다.
     *
     * <p>예전 기본값은 항상 확인(MANUAL)이었다. 그러면 처음 쓰는 사람은 연동을 붙이고도 달력에 아무
     * 것도 들어오지 않고, 받은함에 쌓이는 제안을 하나하나 눌러야 했다. 2026-09-28에 자동을 기본으로
     * 바꾸었다. 이미 저장된 기본값을 옮긴 방법은 {@code V20260928_2052__automation_two_modes.sql}에 있다.
     *
     * <p>자동이 기본이어도 조용히 틀리는 길은 막혀 있다. 신뢰도가 조치별 문턱
     * ({@link #meetsMinimumConfidence})에 못 미치면 확인을 받고, 취소는 모드와 무관하게 늘 묻는다.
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
     * <p>재정의는 사용자가 연동한 곳마다 따로 두고 싶을 때 <b>스스로</b> 만든다.
     */
    public static AutomationSettings defaults(UUID userId) {
        return new AutomationSettings(userId, AutomationMode.AUTOMATIC, Map.of(), 0.85);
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
        return modeFor(sourceKey, null);
    }

    /**
     * 이 연동에서 온 입력에 실제로 적용되는 모드. <b>연동 → 출처 → 기본</b> 순으로 좁은 것이 이긴다.
     *
     * <p><b>같은 제공자를 여럿 연동하는 것이 실재한다.</b> Slack은 워크스페이스마다, Discord는
     * 서버(길드)마다 연동 행이 따로 생긴다({@code integration_connections}의
     * {@code (user_id, provider_key, external_account_id)} 유니크). 회사 워크스페이스는 자동으로 넣고
     * 사이드 프로젝트는 확인을 받고 싶은데, 제공자 단위 키 하나로는 그 둘을 가를 수 없었다.
     *
     * <p><b>출처 재정의를 없애지 않는다.</b> "Slack에서 오는 것 전부"는 여전히 쓸모가 있고, 연동을
     * 새로 붙일 때마다 사용자가 하나하나 다시 정하게 만들 이유가 없다 — 새 연동은 제 제공자의
     * 재정의를 물려받고, 다르게 하고 싶을 때만 따로 건다.
     *
     * <p>{@code connectionId}가 {@code null}인 것은 연동에서 온 입력이 아니라는 뜻이다. 직접 입력과
     * 공유하기가 그렇고, 연동이라도 어느 연동인지 못 풀 때가 있다.
     */
    public AutomationMode modeFor(InputSourceKey sourceKey, UUID connectionId) {
        if (connectionId != null) {
            AutomationMode connectionMode = connectionOverrides.get(connectionId);
            if (connectionMode != null) {
                return connectionMode;
            }
        }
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

        Map<UUID, AutomationMode> newConnectionOverrides = new HashMap<>(connectionOverrides);
        if (update.connectionOverrides() != null) {
            update.connectionOverrides().forEach((connectionId, mode) -> {
                if (mode == null) {
                    newConnectionOverrides.remove(connectionId);
                } else {
                    newConnectionOverrides.put(connectionId, mode);
                }
            });
        }

        return new AutomationSettings(
                userId, newDefaultMode, newSourceOverrides, newConnectionOverrides, newMinimumConfidence);
    }
}
