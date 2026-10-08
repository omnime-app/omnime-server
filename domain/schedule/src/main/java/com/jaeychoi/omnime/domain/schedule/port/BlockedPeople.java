package com.jaeychoi.omnime.domain.schedule.port;

import java.util.Set;
import java.util.UUID;

/**
 * 차단 관계(기획 2026-10-08 차단 케이스 정리). 차단은 {@code domain:moderation}의 것이라 {@code app:api}가 채운다. <b>방향을 보지 않는다</b>
 * — 효과가 양쪽에 같이 걸린다(P1). 일정 쪽이 묻는 것은 셋이다: 상대가 만든 일정이 나에게 보이는가(내가 참석자일 때만, S1·S2), 새 모임
 * 일정·일정 조율의 대상에서 처음부터 빼기(S5), 신청할 수 있는 상대의 일정·조율 막기.
 */
@FunctionalInterface
public interface BlockedPeople {

    BlockedPeople NONE = userId -> Set.of();

    /** 이 사람과 어느 쪽으로든 차단 관계인 사람들. */
    Set<UUID> of(UUID userId);

    default boolean between(UUID a, UUID b) {
        return !a.equals(b) && of(a).contains(b);
    }
}
