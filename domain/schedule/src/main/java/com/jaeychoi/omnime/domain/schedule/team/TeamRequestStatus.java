package com.jaeychoi.omnime.domain.schedule.team;

/** 모임 일정 응답의 상태. 갈래마다 뜻은 설계 표(2절)를 따른다. */
public enum TeamRequestStatus {
    PENDING,
    ACCEPTED,
    DECLINED,
    /** 그사이 나갔거나(요청·다시 묻기) 신청자가 취소했다(신청 — 다시 신청할 수 있다). */
    CANCELED,
    /** 답 없이 그 시각이 지났다. */
    EXPIRED
}
