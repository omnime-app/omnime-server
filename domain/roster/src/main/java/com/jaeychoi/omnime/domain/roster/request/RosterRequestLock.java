package com.jaeychoi.omnime.domain.roster.request;

import java.time.Duration;
import java.util.Optional;

/**
 * 신청 받기 정기 작업({@link AdvanceRosterRequests}) <b>한 회차</b>를 한 대만 돌게 한다. 못 잡으면 기다리지 않고 이번 회차를 거른다.
 *
 * <p>정확성은 이 잠금이 아니라 줄마다의 잠금이 지킨다 — 근무표 행을 {@code FOR UPDATE SKIP LOCKED}로 잡고 다시 읽은 뒤 판단하고, 상태
 * (받는 중 → 다듬기, 마감 하루 전 표시)가 한 번만 넘어간다. 잠금은 여러 대가 같은 줄을 함께 훑는 헛수고를 줄인다.
 */
public interface RosterRequestLock {

    /** 잡았으면 놓아 줄 때 되돌려 줄 표식을, 못 잡았으면 빈 값을 준다. */
    Optional<String> tryAcquire(Duration ttl);

    /** 내가 잡은 것만 푼다. */
    void release(String token);
}
