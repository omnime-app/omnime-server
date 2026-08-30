package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleLimitException;
import com.jaeychoi.omnime.domain.schedule.model.CursorPage;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

import lombok.RequiredArgsConstructor;

/**
 * 무한 스크롤용 커서 페이징. 정렬은 {@code startAt ASC, id ASC}로 고정이다.
 *
 * <p>{@code cursor}가 있으면 {@code from}은 무시한다. 둘 다 없으면 현재 시각(주입받은 {@link Clock}
 * 기준)을 기준 시각(anchor)으로 쓴다.
 *
 * <p>포함 조건은 시작 시각이 아니라 {@code COALESCE(endAt, startAt) > anchor}, 즉 "아직 끝나지 않았는지"다.
 * 그렇지 않으면 지금 진행 중인 일정(예: 13:00~15:00 회의를 14:00에 조회)이 {@code startAt < anchor}라는
 * 이유로 목록에서 빠진다. 이 anchor는 첫 페이지에서 정해져 커서에 실리고, 이후 페이지에도 그대로
 * 적용된다 — 그렇지 않으면 진행 중인 일정보다 늦게 시작했지만 이미 끝난 일정이 다음 페이지에 끼어든다.
 */
@RequiredArgsConstructor
public class ListSchedules {

    private final ScheduleRepository schedules;
    private final Clock clock;

    /** 한 번에 가져올 수 있는 최대 개수. 컨트롤러가 아니라 여기서 막는다. */
    public static final int MAX_LIMIT = 100;

    public CursorPage<Schedule> list(UUID userId, OffsetDateTime from, String cursor, int limit) {
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidScheduleLimitException(limit);
        }

        if (cursor != null && !cursor.isBlank()) {
            return schedules.findAfterCursor(userId, ScheduleCursor.decode(cursor), limit);
        }
        OffsetDateTime anchor = from != null ? from : clock.instant().atOffset(ZoneOffset.UTC);
        return schedules.findFromAnchor(userId, anchor, limit);
    }
}
