package com.jaeychoi.omnime.domain.schedule.sharing;

import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSearchCriteria;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 함께하는 일정을 목록 조건으로 읽는다. 조건과 정렬은 {@link ScheduleRepository}의 같은 이름 메서드와 <b>똑같고</b>, 거르는 자리만
 * 소유자({@code user_id = :userId}) 대신 주어진 일정 id다.
 *
 * <p>소유 쿼리에 "또는 내가 멤버인 것"을 더하지 않고 따로 두는 이유: 9월에 맞춘 {@code (user_id, start_at)} 인덱스 계획이
 * {@code OR EXISTS}로 깨진다. 소유자는 멤버가 아니라 두 결과는 겹치지 않는다.
 *
 * <p>돌려주는 일정은 <b>소유자의 모습 그대로</b>다(카테고리·알림도 소유자의 것). 보는 사람의 것으로 갈아 끼우는 일은 부르는 쪽이
 * 한다({@link ScheduleMember#sees}).
 */
public interface JoinedScheduleQueries {

    /** 그 일정들을 상태·기간과 상관없이(삭제 대기 모임의 일정만 뺀다). 알림은 비어 있다(보는 사람의 것으로 갈아 끼울 자리다). */
    List<Schedule> findAllByIdIn(Collection<UUID> ids);

    List<Schedule> findOverlapping(Collection<UUID> ids, OffsetDateTime from, OffsetDateTime to);

    List<Schedule> findCountingDaysStartedBefore(Collection<UUID> ids, OffsetDateTime to);

    /** 카테고리로는 거르지 않는다 — 카테고리는 사람마다 달라 부르는 쪽이 id를 미리 골라 온다. */
    List<Schedule> findOverdue(Collection<UUID> ids, OffsetDateTime since, OffsetDateTime asOf, int limit);

    long countOverdue(Collection<UUID> ids, OffsetDateTime since, OffsetDateTime asOf);

    CursorPage<Schedule> findFromAnchor(Collection<UUID> ids, OffsetDateTime anchor, int limit);

    CursorPage<Schedule> findAfterCursor(Collection<UUID> ids, ScheduleCursor cursor, int limit);

    /**
     * {@code criteria.categoryId()}는 보지 않는다 — 위와 같은 이유로 부르는 쪽이 id를 미리 고른다.
     *
     * @param hidden 일정마다 보는 사람에게 가린 칸. 글자 검색은 가린 메모·장소에서 찾지 않는다 — 찾으면 "메모에 이 말이
     *     있다"가 결과로 새어 나간다. 없는 일정은 가린 것이 없다
     */
    CursorPage<Schedule> search(
            Collection<UUID> ids,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            OffsetDateTime anchor,
            int limit);

    CursorPage<Schedule> searchAfterCursor(
            Collection<UUID> ids,
            Map<UUID, HiddenFields> hidden,
            ScheduleSearchCriteria criteria,
            ScheduleCursor cursor,
            int limit);
}
