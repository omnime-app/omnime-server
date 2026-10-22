package com.jaeychoi.omnime.domain.interpretation.job;

import java.util.List;
import java.util.UUID;

/**
 * 이 사람이 지금 모임 일정을 만들 수 있는 모임 — 멤버이고 진행 중이다. AI 대화에서 고른 모임을 해석 직전에 거른다(보낸 뒤 모임을
 * 나갔거나 모임이 끝났을 수 있다). 모임은 이 모듈이 모르는 도메인이라 {@code app:api}가 채운다.
 */
@FunctionalInterface
public interface AvailableTeams {

    /** 아무 모임도 없는 구현. 설정하지 않은 호출(시험)이 쓴다. */
    AvailableTeams NONE = (userId, teamIds) -> List.of();

    /** 받은 모임 중 만들 수 있는 것, 받은 차례대로. */
    List<UUID> of(UUID userId, List<UUID> teamIds);
}
