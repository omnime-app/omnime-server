package com.jaeychoi.omnime.domain.roster.solve;

/** 계산 한 번의 상태. 근무표의 상태가 아니다 — 계산 중(SOLVING)은 이것이 QUEUED·RUNNING인 동안이다(설계 3절). */
public enum RunStatus {
    QUEUED,
    RUNNING,
    DONE,
    FAILED,
    CANCELLED;

    public boolean active() {
        return this == QUEUED || this == RUNNING;
    }
}
