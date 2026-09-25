package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Instant;
import java.util.UUID;

/**
 * 이번 회차에 집은 방 하나.
 *
 * <p>{@code lastPolledAt}이 비어 있으면 <b>처음 보는 방</b>이다 — 방금 골랐거나, 뺐다가 다시 골랐다. 그때는
 * 글을 싣지 않고 지금 있는 글의 지문만 적는다(연결하기 전 글은 가져오지 않는다).
 *
 * @param failures 연달아 실패한 수. 성공하면 0으로 돌아간다
 */
public record PollTarget(
        UUID connectionId, UUID userId, String providerKey, String externalRoomId, Instant lastPolledAt, int failures) {

    public boolean isFirstSight() {
        return lastPolledAt == null;
    }
}
