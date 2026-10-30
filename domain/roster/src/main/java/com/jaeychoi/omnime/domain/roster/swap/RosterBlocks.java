package com.jaeychoi.omnime.domain.roster.swap;

import java.util.Set;
import java.util.UUID;

/**
 * 근무 바꾸기가 보는 차단 관계. 차단은 {@code domain:moderation}의 것이라 {@code app:api}가 채운다. <b>방향을 보지 않는다</b> — 차단 관계인 두
 * 사람은 서로의 후보에 보이지 않고 서로에게 요청할 수 없다(어느 쪽이 차단했든, 까닭은 말하지 않는다). 모임장의 승인은 차단과 상관없다.
 */
@FunctionalInterface
public interface RosterBlocks {

    RosterBlocks NONE = userId -> Set.of();

    /** 이 사람과 어느 쪽으로든 차단 관계인 사람들. */
    Set<UUID> of(UUID userId);

    default boolean between(UUID a, UUID b) {
        return !a.equals(b) && of(a).contains(b);
    }
}
