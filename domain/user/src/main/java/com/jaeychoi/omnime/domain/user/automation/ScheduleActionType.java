package com.jaeychoi.omnime.domain.user.automation;

/** AI가 제안한 일정에 대해 취할 수 있는 조치. {@link AutomationPolicy}가 조치별로 확인 필요 여부를 판정한다. */
public enum ScheduleActionType {
    CREATE,
    UPDATE,
    CANCEL
}
