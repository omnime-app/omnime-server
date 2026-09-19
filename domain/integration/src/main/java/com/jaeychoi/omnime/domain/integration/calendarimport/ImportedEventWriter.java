package com.jaeychoi.omnime.domain.integration.calendarimport;

import java.util.Optional;
import java.util.UUID;

/**
 * 가져온 이벤트를 우리 일정으로 옮긴다. 일정은 {@code domain:schedule}의 것이고 도메인 모듈끼리는 서로
 * 의존하지 않으므로, 엮는 일은 {@code app:api}가 한다({@link com.jaeychoi.omnime.domain.integration.calendar.SyncedScheduleChecker}와
 * 같은 자리).
 *
 * <p>구현은 읽기 전용 일정만 다룬다. 사용자가 만든 일정을 원본으로 덮거나 지우지 않는다.
 */
public interface ImportedEventWriter {

    /** 일정을 만들고 id를 돌려준다. 같은 이벤트로 이미 만든 일정이 있으면 그것을 원본대로 맞춰 돌려준다. */
    UUID create(UUID userId, RemoteEvent event, ImportOrigin origin);

    /** 원본대로 맞춘다. 그 일정이 이미 없으면 빈 값이다. */
    Optional<UUID> update(UUID userId, UUID scheduleId, RemoteEvent event, ImportOrigin origin);

    /** 이미 없으면 조용히 지나간다. */
    void delete(UUID userId, UUID scheduleId);

    /** 그 제공자에서 가져온 일정을 전부 지운다. */
    void deleteAll(UUID userId, String providerKey);
}
