package com.jaeychoi.omnime.domain.admin.worker;

/** 정기 작업 한 회차의 결과. */
public enum WorkerOutcome {
    OK,
    /** 예외가 회차 밖으로 나왔거나, 워커가 삼킨 실패를 알렸다. 한 단계만 실패해도 회차 전체가 실패다. */
    FAILED,
    /** 다른 대가 잠금을 쥐고 있어 이번 회차를 걸렀다. */
    SKIPPED_LOCK
}
