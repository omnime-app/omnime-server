package com.jaeychoi.omnime.domain.interpretation.job;

/**
 * 해석 잡 하나의 처리 상태. <b>진실은 이 값이다</b> — 큐(Redis)가 통째로 사라져도 이 컬럼만으로
 * 무엇이 남았고 무엇이 끝났는지 복구된다.
 *
 * <p>{@link #NO_SCHEDULE}을 {@link #FAILED}와 나누는 이유는 재시도 때문이다. 잡담 메시지는 실패가
 * 아니라 정상적으로 일정이 없는 것이고, 메신저를 물리면 이쪽이 대다수다. 섞어 두면 다시 돌려도
 * 같은 결과가 나오는 입력을 세 번씩 AI에 넣게 된다.
 */
public enum InterpretationJobStatus {
    /** 큐에 실렸거나, 실렸어야 한다. 복구 스윕이 다시 싣는 대상이다. */
    PENDING,
    /** 워커가 선점했다. 너무 오래 머물면 워커가 죽은 것으로 보고 스윕이 되돌린다. */
    RUNNING,
    /** 해석이 끝나 제안 한 건이 남았다. */
    DONE,
    /** 해석은 끝났고 입력에 일정이 없었다. 다시 돌려도 같으므로 재시도하지 않는다. */
    NO_SCHEDULE,
    /** 재시도 한도까지 실패했다. */
    FAILED;

    /** 더 이상 움직이지 않는 상태. 스윕도 워커도 건드리지 않는다. */
    public boolean terminal() {
        return this == DONE || this == NO_SCHEDULE || this == FAILED;
    }
}
