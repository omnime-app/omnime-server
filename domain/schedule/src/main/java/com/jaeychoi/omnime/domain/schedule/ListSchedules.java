package com.jaeychoi.omnime.domain.schedule;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

/**
 * 무한 스크롤용 커서 페이징. 정렬은 {@code startAt ASC, id ASC}로 고정이다.
 *
 * <p>{@code cursor}가 있으면 {@code from}은 무시한다. 둘 다 없으면 현재 시각(주입받은 {@link Clock}
 * 기준)부터 조회한다.
 */
public class ListSchedules {

    private final ScheduleRepository schedules;
    private final Clock clock;

    public ListSchedules(ScheduleRepository schedules, Clock clock) {
        this.schedules = schedules;
        this.clock = clock;
    }

    public CursorPage<Schedule> list(UUID userId, OffsetDateTime from, String cursor, int limit) {
        if (cursor != null && !cursor.isBlank()) {
            return schedules.findAfterCursor(userId, ScheduleCursor.decode(cursor), limit);
        }
        OffsetDateTime effectiveFrom = from != null ? from : clock.instant().atOffset(ZoneOffset.UTC);
        return schedules.findFromStart(userId, effectiveFrom, limit);
    }
}
