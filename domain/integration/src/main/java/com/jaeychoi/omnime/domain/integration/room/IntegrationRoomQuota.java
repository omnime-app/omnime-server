package com.jaeychoi.omnime.domain.integration.room;

import java.util.Collection;
import java.util.Set;

import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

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

    /** 값이 설정인 이유는 이것이 곧 요금제가 되기 때문이다. 구독이 생기면 코드가 아니라 값이 바뀐다. */
    private final int maxRoomsPerIntegration;

    public int limit() {
        return maxRoomsPerIntegration;
    }

    /**
     * 요청이 담은 id를 <b>중복 없이</b> 센다. 같은 방을 두 번 보냈다고 두 자리를 차지하지 않는다.
     *
     * <p>제공자가 모르는 id도 센다. 그걸 거르려면 제공자에게 먼저 물어야 하는데, 상한을 넘은 요청으로
     * 외부 호출을 일으킬 이유가 없다.
     */
    public void requireWithin(Collection<String> requestedExternalRoomIds) {
        if (Set.copyOf(requestedExternalRoomIds).size() > maxRoomsPerIntegration) {
            throw new PlanLimitExceededException(
                    PlanLimit.INTEGRATION_ROOM_LIMIT, "연동마다 대화방을 최대 " + maxRoomsPerIntegration + "개까지 선택할 수 있어요.");
        }
    }
}
