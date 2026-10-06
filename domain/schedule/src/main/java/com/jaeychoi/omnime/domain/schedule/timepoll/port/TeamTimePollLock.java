package com.jaeychoi.omnime.domain.schedule.timepoll.port;

import java.time.Duration;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdvanceTimePolls;

/**
 * 시간 투표 정기 작업({@link AdvanceTimePolls}) <b>한 회차</b>를 한 대만 돌게 한다. 못 잡으면 기다리지 않고 이번 회차를 거른다.
 *
 * <p>정확성은 이 잠금이 아니라 줄마다의 잠금이 지킨다 — 투표 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고 다시 읽은 뒤 판단한다. 잠금은
 * 여러 대가 같은 줄을 함께 훑는 헛수고를 줄인다. 수명이 있는 이유는 잡은 쪽이 죽어도 다음 회차가 돌아야 하기 때문이다.
 */
public interface TeamTimePollLock {

    /** 잡았으면 놓아 줄 때 되돌려 줄 표식을, 못 잡았으면 빈 값을 준다. */
    Optional<String> tryAcquire(Duration ttl);

    /** 내가 잡은 것만 푼다. */
    void release(String token);
}
