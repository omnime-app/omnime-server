package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Objects;
import java.util.UUID;

/**
 * 이 요청이 <b>모임 연동</b>에서 왔다는 것과 제안에 남길 출처. 있으면 해석은 모임의 제안을 만든다 — 새 일정만(변경·취소는 다음,
 * 제안 P1), 종류를 고르지 않고(모임 일정에는 종류가 없다), 중복은 그 모임의 모임 일정과 견주고, 언제나 확인으로 올린다(저절로 모임 일정을 만들지 않는다).
 *
 * @param providerKey 메신저(카드의 "Slack")
 * @param roomId 제공자 안의 방 id
 * @param roomName 고른 방의 이름(카드의 "general"). 못 찾으면 비어 있다
 */
public record TeamRoute(UUID teamId, String providerKey, String roomId, String roomName) {

    public TeamRoute {
        Objects.requireNonNull(teamId, "teamId");
    }
}
