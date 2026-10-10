package com.jaeychoi.omnime.domain.user.withdrawal;

/** 탈퇴할 때 앱이 고르게 하는 사유. 이름이 앱·운영 콘솔과의 계약이고 표의 CHECK 제약과 같다(기획 2026-10-10). */
public enum WithdrawalReason {
    /** 잘 안 쓰게 됐어요 */
    NOT_USING,
    /** 쓰기 불편해요 */
    INCONVENIENT,
    /** 필요한 기능이 없어요 */
    MISSING_FEATURE,
    /** 다른 앱을 쓸래요 */
    SWITCHING_APP,
    /** 기타 — 이것만 글을 함께 받는다 */
    OTHER
}
