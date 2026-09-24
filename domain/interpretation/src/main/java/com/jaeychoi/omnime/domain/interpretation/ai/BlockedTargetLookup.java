package com.jaeychoi.omnime.domain.interpretation.ai;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;

/**
 * 기간 안의 <b>바꿀 수 없는 일정</b> — 공휴일과 외부 캘린더에서 가져온 일정. 대상을 못 찾았을 때 사용자가 가리킨
 * 것이 이것들 중 하나였는지 보려고 쓴다. 공휴일·일정·연동은 이 모듈이 모르는 도메인이라 {@code app:api}가 채운다.
 *
 * <p>이름을 맞대는 일은 여기서 하지 않는다({@link BlockedMatch#isNamedBy}). 규칙이 도메인에 한 곳으로 모인다.
 * 순서는 공휴일이 먼저다.
 */
@FunctionalInterface
public interface BlockedTargetLookup {

    /** 찾지 않는 구현. 설정하지 않은 호출(시험)이 쓴다. */
    BlockedTargetLookup NONE = (userId, from, to) -> List.of();

    List<BlockedMatch> within(UUID userId, OffsetDateTime from, OffsetDateTime to);
}
