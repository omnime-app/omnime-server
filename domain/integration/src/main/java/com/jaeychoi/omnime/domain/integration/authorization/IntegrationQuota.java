package com.jaeychoi.omnime.domain.integration.authorization;

import java.util.UUID;

import com.jaeychoi.omnime.domain.integration.connection.IntegrationConnectionRepository;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.UserLimit;

import lombok.RequiredArgsConstructor;

/**
 * 한 사람이 붙일 수 있는 연동 수 — <b>내가 모임장인 모임들을 합쳐</b> 센다(무료 2개, 한 모임에 둘이든 두 모임에 하나씩이든).
 * 다른 사람이 모임장인 모임의 연동은 내 수에 들지 않고, 해제를 기다리는 줄(모임장 넘기기·종료)도 빠진다.
 *
 * <p><b>해석 한도와 다른 종류의 상한이다.</b> 저쪽은 한 달 동안 몇 번 썼는지를 세고 달이 바뀌면 스스로
 * 풀리지만, 이쪽은 <b>지금 이 순간 몇 개가 붙어 있는지</b>다. 기다린다고 풀리지 않으므로 사용자가 할
 * 일은 하나를 빼거나 구독하는 것뿐이고, 화면도 "언제 초기화됩니다"를 말해서는 안 된다.
 *
 * <p>따로 꺼내 둔 이유는 이 숫자를 읽어야 하는 곳이 둘이기 때문이다 — 연동을 늘리려는 자리와,
 * 사용량을 보여 주는 자리. 상한을 아는 곳이 하나면 두 화면이 서로 다른 숫자를 말하는 일이 없다.
 */
@RequiredArgsConstructor
public class IntegrationQuota {

    private final IntegrationConnectionRepository connections;

    /** 값이 설정인 이유는 이것이 곧 요금제가 되기 때문이다. 구독이 생기면 코드가 아니라 값이 바뀐다. */
    /** 붙일 수 있는 연동 수. <b>요금제마다 다르다.</b> */
    private final UserLimit maxConnections;

    /** 모두에게 같은 상한. 요금제를 모르는 자리(테스트)에서 쓴다. */
    public IntegrationQuota(IntegrationConnectionRepository connections, int maxConnections) {
        this(connections, UserLimit.fixed(maxConnections));
    }

    public int used(UUID userId) {
        return connections.countLiveByUserId(userId);
    }

    public int limit(UUID userId) {
        return maxConnections.of(userId);
    }

    /** 자리가 없으면 막는다. 문구가 "잠시 후 다시"가 아닌 이유는 기다려서 풀리는 상한이 아니어서다. */
    public void requireRoomForAnother(UUID userId) {
        int limit = maxConnections.of(userId);
        if (used(userId) >= limit) {
            throw new PlanLimitExceededException(PlanLimit.INTEGRATION_LIMIT, "연동은 모든 모임을 합쳐 " + limit + "개까지 할 수 있어요");
        }
    }
}
