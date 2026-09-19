package com.jaeychoi.omnime.domain.integration.room;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;
import com.jaeychoi.omnime.support.common.UserLimit;

import lombok.RequiredArgsConstructor;

/**
 * 연동 하나가 고를 수 있는 대화방 수.
 *
 * <p>연동 수와 같은 종류의 상한이다 — 지금 고른 개수가 조건이라 기다린다고 풀리지 않고, 사용자가 할
 * 일은 방을 하나 빼거나 구독하는 것뿐이다.
 *
 * <p><b>저장소가 아니라 선택을 저장하는 자리에서만 본다.</b> 저장소의 통째 교체는 방 이름을 맞추는
 * 목록 조회도 부르는데, 상한이 생기기 전에 이미 더 많이 고른 연동이 거기서 막히면 목록조차 열지 못해
 * 방을 뺄 방법이 사라진다.
 *
 * <p>따로 꺼내 둔 이유는 연동 수 상한과 같다 — 선택을 저장하는 자리와 사용량을 보여 주는 자리가 같은
 * 숫자를 봐야 한다.
 */
@RequiredArgsConstructor
public class IntegrationRoomQuota {

    /** 요금제가 정한다 — 무료와 구독자가 다른 값을 본다. */
    private final UserLimit maxRoomsPerIntegration;

    /** 모두에게 같은 상한. 요금제를 모르는 자리(테스트)에서 쓴다. */
    public IntegrationRoomQuota(int maxRoomsPerIntegration) {
        this(UserLimit.fixed(maxRoomsPerIntegration));
    }

    public int limit(UUID userId) {
        return maxRoomsPerIntegration.of(userId);
    }

    /**
     * 요청이 담은 id를 <b>중복 없이</b> 센다. 같은 방을 두 번 보냈다고 두 자리를 차지하지 않는다.
     *
     * <p>제공자가 모르는 id도 센다. 그걸 거르려면 제공자에게 먼저 물어야 하는데, 상한을 넘은 요청으로
     * 외부 호출을 일으킬 이유가 없다.
     */
    public void requireWithin(UUID userId, Collection<String> requestedExternalRoomIds) {
        int limit = maxRoomsPerIntegration.of(userId);
        if (Set.copyOf(requestedExternalRoomIds).size() > limit) {
            throw new PlanLimitExceededException(
                    PlanLimit.INTEGRATION_ROOM_LIMIT, "연동마다 대화방을 최대 " + limit + "개까지 선택할 수 있어요.");
        }
    }
}
