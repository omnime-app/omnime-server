package com.jaeychoi.omnime.domain.admin.worker;

/** 워커 표의 두 종류. 줄마다 볼 칸이 다르다. */
public enum WorkerKind {
    /** {@code @Scheduled} 회차 — 시작·끝·결과·처리 수. */
    SCHEDULED,
    /** 계속 도는 루프·상시 연결 — 하트비트·재시작 횟수(연결이면 연결 상태). */
    RESIDENT
}
