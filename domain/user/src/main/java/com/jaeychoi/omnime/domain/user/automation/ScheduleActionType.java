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
 * <p><b>취소도 자동 모드에서는 하한(0.95)을 넘으면 바로 반영한다</b>(2026-10-29 사용자 결정 "삭제도 자동"). 예전에는 어느
 * 모드에서도 묻었다 — 잘못 지운 일정은 달력에서 그냥 사라져 알아챌 계기가 없다는 까닭이었다. 지금은 사람이 대화에서 시킨 지우기라
 * 바로 한 일이 "지웠어요" 카드로 대화에 남고 [되돌리기](7일)가 붙는다. 사람이 없는 메신저에서 온 취소는 여전히 묻는다(그 판정은
 * 출처를 아는 쪽이 한다). 여러 건·"전부" 취소를 묻는 것도 해석이 그대로 둔다.
 */
public enum ScheduleActionType {
    /** 사용자가 정한 값을 그대로 쓴다. 되돌리는 비용이 가장 싸다. */
    CREATE(0.0, true),
    UPDATE(0.90, true),
    /** 틀렸을 때 잃는 것이 가장 크다 — 가장 높은 하한을 둔다. */
    CANCEL(0.95, true);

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
