package com.jaeychoi.omnime.domain.user.automation;

/**
 * AI가 찾아낸 일정을 자동으로 반영할지 사용자 확인을 받을지 결정하는 모드.
 *
 * <p>{@code AUTOMATIC}: 생성·변경·취소는 조치별 하한을 넘으면 자동(취소는 2026-10-29부터). {@code MANUAL}: 전부 확인(기본값,
 * 2026-09-29). 조치별 하한은 {@link ScheduleActionType}에 있다.
 *
 * <p>예전에는 생성만 자동인 반자동({@code SEMI_AUTOMATIC})이 사이에 있었고, 2026-09-28에 둘로 줄였다.
 * 반자동이 자동과 가르던 것은 "변경을 묻느냐" 하나뿐인데, 변경은 자동 모드에서도 생성보다 높은 신뢰도
 * 하한({@link ScheduleActionType#confidenceFloor()})을 넘어야 반영된다. 옛 값을 받아 주는 길은 두지
 * 않는다 — 요청에 이 값이 오면 알 수 없는 값으로 400이고, 저장된 값은 마이그레이션이 자동으로 옮겼다.
 */
public enum AutomationMode {
    AUTOMATIC,
    MANUAL
}
