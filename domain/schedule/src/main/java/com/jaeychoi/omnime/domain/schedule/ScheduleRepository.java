package com.jaeychoi.omnime.domain.schedule;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface ScheduleRepository {

    /** 전체 저장(insert/update)과 알림 목록 전체 교체를 한 단위로 처리한다. */
    Schedule save(Schedule schedule);

    /** 소유자까지 함께 확인한다. 다른 사용자의 일정이면 빈 값이다. */
    Optional<Schedule> findByIdAndUserId(UUID id, UUID userId);

    /**
     * {@code startAt >= from}인 일정을 {@code startAt ASC, id ASC}로 최대 {@code limit}개 반환한다.
     * 첫 페이지(커서 없음) 조회에 쓴다.
     */
    CursorPage<Schedule> findFromStart(UUID userId, OffsetDateTime from, int limit);

    /**
     * {@code (startAt, id) > (cursor.startAt(), cursor.id())}인 일정을 {@code startAt ASC, id ASC}로
     * 최대 {@code limit}개 반환한다. 같은 시각에 시작하는 일정이 흔해서 id를 타이브레이커로 쓴다.
     */
    CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit);

    /** 소유권 확인은 호출자 책임이다. 존재를 이미 확인한 id만 넘긴다. */
    void deleteById(UUID id);
}
