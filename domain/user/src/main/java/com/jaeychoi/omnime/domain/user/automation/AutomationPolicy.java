package com.jaeychoi.omnime.domain.user.automation;

/**
 * 자동 처리 여부를 판정하는 순수 정책 함수. 상태가 없고 부작용도 없다. AI Inbox가 실제 자동 처리를
 * 구현할 때 이 판정을 그대로 재사용한다.
 *
 * <p>신뢰도가 사용자의 최소 신뢰도({@link AutomationSettings#minimumConfidence()}) 미달이면 모드와
 * 무관하게 항상 확인이 필요하다. 임계값을 넘긴 경우에만 입력 출처에 적용되는 모드
 * ({@link AutomationSettings#modeFor(InputSourceKey)})로 확인 필요 여부를 정한다.
 */
public final class AutomationPolicy {

    private AutomationPolicy() {}

    public static boolean requiresConfirmation(
            AutomationSettings settings, ScheduleActionType actionType, double confidence, InputSourceKey sourceKey) {
        if (!settings.meetsMinimumConfidence(confidence)) {
            return true;
        }

        AutomationMode mode = settings.modeFor(sourceKey);
        return switch (mode) {
            case AUTOMATIC -> false;
            case MANUAL -> true;
            case SEMI_AUTOMATIC -> actionType != ScheduleActionType.CREATE;
        };
    }
}
