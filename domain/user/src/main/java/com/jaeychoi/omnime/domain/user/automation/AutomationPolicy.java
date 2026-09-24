package com.jaeychoi.omnime.domain.user.automation;

import java.util.UUID;

/**
 * 자동 처리 여부를 판정하는 순수 정책 함수. 상태가 없고 부작용도 없다. AI Inbox가 실제 자동 처리를
 * 구현할 때 이 판정을 그대로 재사용한다.
 *
 * <p>신뢰도가 그 조치의 문턱({@link AutomationSettings#meetsMinimumConfidence}) 미달이면 모드와
 * 무관하게 항상 확인이 필요하다. 문턱은 사용자가 정한 최소 신뢰도와 조치별 하한 중 높은 쪽이다 —
 * 변경·취소는 설정을 낮춰 두어도 조용히 반영되지 않는다. 문턱을 넘긴 경우에만 입력 출처에 적용되는
 * 모드({@link AutomationSettings#modeFor(InputSourceKey)})로 확인 필요 여부를 정한다. 다만 자동으로
 * 반영하지 않는 조치({@link ScheduleActionType#appliesAutomatically()}, 취소)는 모드와 무관하게 묻는다.
 */
public final class AutomationPolicy {

    private AutomationPolicy() {}

    public static boolean requiresConfirmation(
            AutomationSettings settings, ScheduleActionType actionType, double confidence, InputSourceKey sourceKey) {
        return requiresConfirmation(settings, actionType, confidence, sourceKey, null);
    }

    /**
     * 어느 연동에서 왔는지까지 아는 판정. 모드는 <b>연동 → 출처 → 기본</b> 순으로 좁은 것이 이긴다
     * ({@link AutomationSettings#modeFor(InputSourceKey, UUID)}).
     *
     * <p><b>신뢰도 하한은 그 앞에 있다.</b> 연동별로 자동을 골랐더라도 조치별 하한을 넘지 못한 해석은
     * 여전히 확인을 받는다 — 어느 칸에서 자동을 골랐든 그 선 아래로는 내려가지 않는다.
     */
    public static boolean requiresConfirmation(
            AutomationSettings settings,
            ScheduleActionType actionType,
            double confidence,
            InputSourceKey sourceKey,
            UUID connectionId) {
        if (!settings.meetsMinimumConfidence(actionType, confidence)) {
            return true;
        }
        // 취소는 "모두 자동"에서도 묻는다. 잘못 지운 일정은 알아채기 어렵고, 되돌리기는 알아챈 뒤에야 쓸 수 있다.
        if (!actionType.appliesAutomatically()) {
            return true;
        }

        AutomationMode mode = settings.modeFor(sourceKey, connectionId);
        return switch (mode) {
            case AUTOMATIC -> false;
            case MANUAL -> true;
            case SEMI_AUTOMATIC -> actionType != ScheduleActionType.CREATE;
        };
    }
}
