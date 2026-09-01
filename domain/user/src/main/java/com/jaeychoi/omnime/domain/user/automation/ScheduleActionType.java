package com.jaeychoi.omnime.domain.user.automation;

/**
 * AI가 제안한 일정에 대해 취할 수 있는 조치. {@link AutomationPolicy}가 조치별로 확인 필요 여부를
 * 판정한다.
 *
 * <p>조치마다 <b>틀렸을 때 잃는 것이 다르다.</b> 잘못된 생성은 사용자가 지우면 그만이지만, 잘못된
 * 변경은 원래 시각을 덮어써 무엇이었는지 알 수 없게 만들고, 잘못된 취소는 일정을 달력에서 지운다.
 * 그래서 조치별 하한을 여기에 둔다 — 사용자가 최소 신뢰도를 낮춰 두었더라도 자동 반영은 이 선
 * 아래로 내려가지 않는다({@link AutomationSettings#meetsMinimumConfidence}).
 */
public enum ScheduleActionType {
    /** 사용자가 정한 값을 그대로 쓴다. 되돌리는 비용이 가장 싸다. */
    CREATE(0.0),
    UPDATE(0.90),
    CANCEL(0.95);

    private final double confidenceFloor;

    ScheduleActionType(double confidenceFloor) {
        this.confidenceFloor = confidenceFloor;
    }

    /** 사용자 설정과 무관하게 자동 반영이 넘어야 하는 하한. */
    public double confidenceFloor() {
        return confidenceFloor;
    }
}
