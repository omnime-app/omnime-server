package com.jaeychoi.omnime.domain.interpretation.proposal;

import java.time.LocalDate;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * 일정들의 <b>지금</b> 시각. 수락하기 전에 찾을 때의 시각({@link TargetSnapshot})과 견주는 데 쓴다. 일정은 이
 * 모듈이 모르는 도메인이라 {@code app:api}가 채운다.
 *
 * <p>키는 그 사용자의 일정 중 찾은 것뿐이다. 지워진 일정은 키가 없고, 그것은 반영하는 자리가 "이미 지워진 일정"으로
 * 알린다. 한 번에 읽는다.
 */
public interface TargetTimesLookup {

    Map<UUID, TargetSnapshot> timesOf(UUID userId, Collection<UUID> scheduleIds);

    /**
     * 반복 대상들의 <b>그 회차</b>(원래 날짜)의 지금 시각(회차 예외 반영). 그 회차가 지워졌거나 더는 회차가 아니면 빈 값이다.
     * 일정이 지워졌으면 키가 없다. 기본 구현은 아무것도 모른다(대역) — 그러면 회차 단위로 견주지 않는다.
     */
    default Map<UUID, Optional<TargetSnapshot>> occurrenceTimesOf(UUID userId, Map<UUID, LocalDate> occurrences) {
        return Map.of();
    }
}
