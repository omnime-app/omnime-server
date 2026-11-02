package com.jaeychoi.omnime.domain.admin.queue;

/** 근무표 계산 큐 목록이 거를 수 있는 상태. 부분 색인({@code idx_roster_solve_runs_active})에 든 둘뿐이다. */
public enum RosterQueueStatus {
    QUEUED,
    RUNNING
}
