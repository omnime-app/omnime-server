package com.jaeychoi.omnime.domain.moderation.report.inbox;

/**
 * 신고한 사람에게 보이는 신고의 상태. <b>둘뿐이다</b> — 조치했는지(정지·숨김) 문제 없음으로 닫았는지는 신고한 사람에게 알리지 않는다
 * (기획 2026-10-08 Q7). 운영자가 처리했으면 어느 쪽이든 {@link #ANSWERED}다.
 */
public enum MyReportStatus {
    /** 운영팀이 아직 처리하지 않았다. */
    RECEIVED,
    /** 운영팀이 처리했다. */
    ANSWERED
}
