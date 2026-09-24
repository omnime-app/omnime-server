package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

/**
 * 일정들의 <b>지금</b> 시각. 수락하기 전에 찾을 때의 시각({@link TargetSnapshot})과 견주는 데 쓴다. 일정은 이
 * 모듈이 모르는 도메인이라 {@code app:api}가 채운다.
 *
 * <p>키는 그 사용자의 일정 중 찾은 것뿐이다. 지워진 일정은 키가 없고, 그것은 반영하는 자리가 "이미 지워진 일정"으로
 * 알린다. 한 번에 읽는다.
 */
@FunctionalInterface
public interface TargetTimesLookup {

    Map<UUID, TargetSnapshot> timesOf(UUID userId, Collection<UUID> scheduleIds);
}
