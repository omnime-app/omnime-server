package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.Duration;
import java.util.Optional;

/**
 * 근무 종료 알림 정기 작업({@link AskShiftOvertimes}) <b>한 회차</b>를 한 대만 돌게 한다. 못 잡으면 기다리지 않고 이번 회차를 거른다.
 *
 * <p>정확성은 이 잠금이 아니라 근무 × 사람 줄({@link ShiftOvertimeAsks#claim})이 지킨다 — 잠금이 수명을 넘겨 두 대가 겹쳐도 줄을 넣은
 * 쪽만 보낸다. 잠금은 여러 대가 같은 근무를 함께 훑는 헛수고를 줄인다.
 */
public interface ShiftOvertimeAskLock {

    /** 잡았으면 놓아 줄 때 되돌려 줄 표식을, 못 잡았으면 빈 값을 준다. */
    Optional<String> tryAcquire(Duration ttl);

    /** 내가 잡은 것만 푼다. */
    void release(String token);
}
