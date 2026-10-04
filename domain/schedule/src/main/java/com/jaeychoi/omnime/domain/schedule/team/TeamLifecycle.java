package com.jaeychoi.omnime.domain.schedule.team;

/** 모임의 상태. 일정 쪽이 쓰는 모습이라 모임 모듈의 타입을 쓰지 않는다. */
public enum TeamLifecycle {
    /** 진행 중. */
    ACTIVE,
    /** 끝남 — 모임 일정은 모두에게 보기만이다. */
    ARCHIVED,
    /** 삭제 대기 — 모임 일정은 모두에게 보이지 않는다. */
    PENDING_DELETE
}
