package com.jaeychoi.omnime.domain.user.automation;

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
        if (!settings.meetsMinimumConfidence(actionType, confidence)) {
            return true;
        }
        // 취소는 "모두 자동"에서도 묻는다. 잘못 지운 일정은 알아채기 어렵고, 되돌리기는 알아챈 뒤에야 쓸 수 있다.
        if (!actionType.appliesAutomatically()) {
            return true;
        }

        AutomationMode mode = settings.modeFor(sourceKey);
        return switch (mode) {
            case AUTOMATIC -> false;
            case MANUAL -> true;
        };
    }
}
