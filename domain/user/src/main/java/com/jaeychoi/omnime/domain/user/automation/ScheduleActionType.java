package com.jaeychoi.omnime.domain.user.automation;

/**
 * AI가 제안한 일정에 대해 취할 수 있는 조치. {@link AutomationPolicy}가 조치별로 확인 필요 여부를
 * 판정한다.
 *
 * <p>조치마다 <b>틀렸을 때 잃는 것이 다르다.</b> 잘못된 생성은 사용자가 지우면 그만이지만, 잘못된
 * 변경은 원래 시각을 덮어써 무엇이었는지 알 수 없게 만들고, 잘못된 취소는 일정을 달력에서 지운다.
 * 그래서 조치별 하한을 여기에 둔다 — 사용자가 최소 신뢰도를 낮춰 두었더라도 자동 반영은 이 선
 * 아래로 내려가지 않는다({@link AutomationSettings#meetsMinimumConfidence}).
 *
 * <p><b>취소는 어느 모드에서도 자동으로 반영하지 않는다</b>({@link #appliesAutomatically()}). 잘못 지운
 * 일정은 달력에서 그냥 사라져, 사용자는 틀렸다는 것을 알아챌 계기가 없다. 지운 일정을 되돌리는 길(7일)이
 * 있지만 되돌리기는 <b>알아챈 사람만</b> 쓸 수 있다 — 모르는 사이에 지워진 일정에는 소용이 없다.
 */
public enum ScheduleActionType {
    /** 사용자가 정한 값을 그대로 쓴다. 되돌리는 비용이 가장 싸다. */
    CREATE(0.0, true),
    UPDATE(0.90, true),
    /**
     * 늘 묻는다. 하한을 그대로 두는 이유는 물은 까닭을 가르기 위해서다 — 하한 미달이면 신뢰도 때문에,
     * 넘으면 이 조치라서 물은 것이다.
     */
    CANCEL(0.95, false);

    private final double confidenceFloor;
    private final boolean appliesAutomatically;

    ScheduleActionType(double confidenceFloor, boolean appliesAutomatically) {
        this.confidenceFloor = confidenceFloor;
        this.appliesAutomatically = appliesAutomatically;
    }

    /** 자동 모드가 이 조치를 확인 없이 반영할 수 있는지. 거짓이면 모드와 무관하게 늘 묻는다. */
    public boolean appliesAutomatically() {
        return appliesAutomatically;
    }

    /** 사용자 설정과 무관하게 자동 반영이 넘어야 하는 하한. */
    public double confidenceFloor() {
        return confidenceFloor;
    }
}
