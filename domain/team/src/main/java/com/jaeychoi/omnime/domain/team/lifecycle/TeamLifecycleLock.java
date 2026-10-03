package com.jaeychoi.omnime.domain.team.lifecycle;

import java.time.Duration;
import java.util.Optional;

/**
 * 모임 수명 작업({@link AdvanceTeamLifecycle}) <b>한 회차</b>를 한 대만 돌게 한다.
 *
 * <p><b>못 잡으면 기다리지 않고 이번 회차를 거른다.</b> 남이 지금 돌고 있다는 뜻이다.
 *
 * <p><b>이 잠금이 정확성을 지키는 것은 아니다.</b> 모임마다 행을 잠그고 상태를 다시 읽은 뒤에만 바꾸고, 곧 끝남 알림은 모임 행에
 * 적은 표식과 푸시 장부가 한 번만 통과시킨다. 잠금은 여러 대가 같은 모임들을 함께 집어 헛도는 것을 줄인다.
 *
 * <p>수명이 있는 이유는 잡은 쪽이 죽어도 다음 회차가 돌아야 하기 때문이다.
 */
public interface TeamLifecycleLock {

    /** 잡았으면 놓아 줄 때 되돌려 줄 표식을, 못 잡았으면 빈 값을 준다. */
    Optional<String> tryAcquire(Duration ttl);

    /** 내가 잡은 것만 푼다. 수명이 지나 남이 새로 잡았다면 표식이 달라 건드리지 않는다. */
    void release(String token);
}
