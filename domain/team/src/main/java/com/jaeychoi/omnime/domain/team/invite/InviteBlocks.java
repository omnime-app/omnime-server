package com.jaeychoi.omnime.domain.team.invite;

import java.util.UUID;

/**
 * 초대로 들어올 때 보는 차단(기획 2026-10-08 L1·L3). 차단은 {@code domain:moderation}의 것이라 {@code app:api}가 채운다. 방향이 있다 —
 * 모임장이 들어오는 사람을 차단했으면 초대가 없는 것처럼 보이고(L1, 차단당한 사람에게 알리지 않는다), 들어오는 사람이 모임장을 차단했으면
 * 사실대로 막는다(L3). 제3자의 모임은 막지 않는다(L2).
 */
@FunctionalInterface
public interface InviteBlocks {

    InviteBlocks NONE = (blocker, blocked) -> false;

    /** {@code blocker}가 {@code blocked}를 차단했나. */
    boolean blocked(UUID blocker, UUID blocked);
}
