package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * 같은 방의 재공지인지 <b>모임 일정</b>에서 본다. 개인 해석이 내 달력에서 보는 것({@link DetectDuplicateSchedule})을 모임 연동은
 * 그 모임의 모임 일정에서 본다 — 같은 방에서 같은 때에 이미 모임 일정이 만들어졌으면 자동으로 또 만들지 않고 묻는다. 모임 일정은
 * {@code domain:schedule}의 것이라 {@code app:api}가 채운다.
 */
@FunctionalInterface
public interface TeamDuplicateLookup {

    TeamDuplicateLookup NONE = (teamId, origin, startAt) -> false;

    boolean alreadyInTeam(UUID teamId, InterpretationOrigin origin, OffsetDateTime startAt);
}
