package com.jaeychoi.omnime.domain.user.automation;

/**
 * AI가 찾아낸 일정을 자동으로 반영할지 사용자 확인을 받을지 결정하는 모드.
 *
 * <p>{@code AUTOMATIC}: 생성·수정·취소 모두 자동. {@code SEMI_AUTOMATIC}: 생성은 자동, 수정·취소는
 * 확인(기본값). {@code MANUAL}: 전부 확인.
 */
public enum AutomationMode {
    AUTOMATIC,
    SEMI_AUTOMATIC,
    MANUAL
}
