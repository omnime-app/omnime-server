package com.jaeychoi.omnime.domain.interpretation.ai;

import java.util.Objects;
import java.util.UUID;

/**
 * 이 요청의 제안이 <b>모임</b>의 것이 된다는 것과 제안에 남길 출처. 있으면 해석은 모임의 제안을 만든다 — 새 일정만(변경·취소는 다음,
 * 제안 P1), 종류를 고르지 않고(모임 일정에는 종류가 없다), 중복은 그 모임의 모임 일정과 견주고, 언제나 확인으로 올린다(저절로 모임 일정을 만들지 않는다).
 *
 * <p>둘에서 온다 — 모임 연동의 방(출처가 있고 멤버 모두가 함께 본다)과, AI 대화에서 {@code @}으로 고른 모임({@code asked}, 출처가 없고
 * 요청한 사람만 본다).
 *
 * @param providerKey 메신저(카드의 "Slack"). 고른 모임에는 없다
 * @param roomId 제공자 안의 방 id. 고른 모임에는 없다
 * @param roomName 고른 방의 이름(카드의 "general"). 못 찾거나 고른 모임이면 비어 있다
 * @param asked AI 대화에서 사용자가 고른 모임이다
 */
public record TeamRoute(UUID teamId, String providerKey, String roomId, String roomName, boolean asked) {

    public TeamRoute {
        Objects.requireNonNull(teamId, "teamId");
    }

    /** 모임 연동의 방에서 온 요청. */
    public TeamRoute(UUID teamId, String providerKey, String roomId, String roomName) {
        this(teamId, providerKey, roomId, roomName, false);
    }

    /** AI 대화에서 {@code @}으로 고른 모임. */
    public static TeamRoute asked(UUID teamId) {
        return new TeamRoute(teamId, null, null, null, true);
    }
}
