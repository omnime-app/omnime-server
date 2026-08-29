package com.jaeychoi.omnime.domain.schedule;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ScheduleRepository {

    /** 전체 저장(insert/update)과 알림 목록 전체 교체를 한 단위로 처리한다. */
    Schedule save(Schedule schedule);

    /** 소유자까지 함께 확인한다. 다른 사용자의 일정이면 빈 값이다. */
    Optional<Schedule> findByIdAndUserId(UUID id, UUID userId);

    /**
     * {@code COALESCE(endAt, startAt) > anchor}인, 즉 아직 끝나지 않은 일정을 {@code startAt ASC, id
     * ASC}로 최대 {@code limit}개 반환한다. 첫 페이지(커서 없음) 조회에 쓴다.
     */
    CursorPage<Schedule> findFromAnchor(UUID userId, OffsetDateTime anchor, int limit);

    /**
     * {@code COALESCE(endAt, startAt) > cursor.anchor()}이면서 {@code (startAt, id) >
     * (cursor.startAt(), cursor.id())}인 일정을 {@code startAt ASC, id ASC}로 최대 {@code limit}개
     * 반환한다. 같은 시각에 시작하는 일정이 흔해서 id를 타이브레이커로 쓴다. {@code anchor}는 페이지가
     * 넘어가도 첫 페이지 기준 그대로 유지해야 이미 끝난 일정이 뒤늦게 끼어들지 않는다.
     */
    CursorPage<Schedule> findAfterCursor(UUID userId, ScheduleCursor cursor, int limit);

    /**
     * {@code [from, to)}와 겹치는 일정을 {@code startAt ASC, id ASC}로 전부 반환한다. 페이징하지 않는다
     * — 호출자가 조회 기간 상한을 강제한다.
     *
     * <p>두 가지 조건 중 하나만 맞으면 포함한다.
     *
     * <ul>
     *   <li>단일 일정: {@code startAt < to AND COALESCE(endAt, startAt) > from}
     *   <li>반복 계열: {@code recurrence <> NONE AND startAt <= to AND (recurrenceEndAt IS NULL OR
     *       recurrenceEndAt >= from)}
     * </ul>
     *
     * <p>반복 계열은 첫 회차가 기간보다 한참 앞서도 기간 안에 회차가 있을 수 있으므로 겹침 판정으로는
     * 걸러진다. 회차로 펼치지 않고 계열 행을 한 번만 반환한다 — 펼치는 일은 클라이언트가 한다.
     */
    List<Schedule> findOverlapping(UUID userId, OffsetDateTime from, OffsetDateTime to);

    /** 소유권 확인은 호출자 책임이다. 존재를 이미 확인한 id만 넘긴다. */
    void deleteById(UUID id);
}
