package com.jaeychoi.omnime.domain.integration.calendar.disconnect;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * 한 캘린더 제공자와 짝지어진 이 사용자의 일정들. 일정은 {@code domain:schedule}의 것이고 도메인 모듈끼리는 서로 의존하지
 * 않으므로 엮는 일은 {@code app:api}가 한다({@link com.jaeychoi.omnime.domain.integration.calendar.SyncedScheduleChecker}와
 * 같은 자리).
 *
 * <p>소유한 일정만 다룬다. 함께하는 일정의 짝은 소유자 기기의 것이라, 함께하는 사람의 동기화 끄기가 그것을 지우거나 풀면 안
 * 된다.
 */
public interface SyncedSchedulePairs {

    /** 일정 id 오름차순으로 {@code after} 뒤에서 최대 {@code limit}개. */
    List<Pair> page(UUID userId, String providerKey, Optional<UUID> after, int limit);

    /**
     * 짝 하나. 앱이 동기화를 끄기 전에 "몇 개를 지우고 몇 개의 짝을 푸는지"를 세고, 애플 캘린더에 남은 표식이 이 계정의 것인지
     * 가르는 데 쓴다.
     *
     * @param externalEventId 외부 캘린더가 발급한 이벤트 id
     * @param imported 외부 원본을 가져온 사본으로 적혀 있는가. 거짓이어도 옛 사본일 수 있다 — 적기 전에 가져온 것이다
     * @param shared 함께하는 사람이 한 명이라도 있는가
     */
    record Pair(UUID scheduleId, String externalEventId, boolean imported, boolean shared) {}
}
