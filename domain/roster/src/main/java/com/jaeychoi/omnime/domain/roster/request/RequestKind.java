package com.jaeychoi.omnime.domain.roster.request;

/** 신청 한 날의 표시(화면 3절). 칠하지 않은 날은 무엇이든 괜찮은 날이다. */
public enum RequestKind {
    /**
     * 안 돼요 — 반드시 지킨다. 그날은 모임장이 칠할 수 없고("조건 무시하고 추가"로도) 계산도 넣지 않는다. 그 칸은 물어보기 수락으로만 채운다 —
     * 수락하면 그날의 "안 돼요"가 빠진다.
     */
    UNAVAILABLE,
    /** 휴무 희망 — 되도록 들어준다. 경고가 아니라 신청 반영 숫자로 보인다. */
    OFF_WISH,
    /** 그 근무를 원해요 — 되도록. 근무 시간대 하나를 가리킨다. */
    SHIFT_WISH
}
