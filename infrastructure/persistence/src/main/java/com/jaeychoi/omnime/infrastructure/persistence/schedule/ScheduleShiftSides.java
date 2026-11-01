package com.jaeychoi.omnime.infrastructure.persistence.schedule;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.model.PersonalShift;

/**
 * 일정의 근무 곁 줄({@code schedule_shifts}, 재설계 PR-C 4-2). 저장소 조각이라 부르는 쪽의 트랜잭션에서 돈다.
 *
 * <p><b>"근무인가"는 이 줄이 있나 하나다.</b> 개인 근무는 근무 종류의 시간대를, 근무표 근무는 근무표의 시간대를 가리킨다. 근무의 값(약칭·이름·색·휴게)은
 * {@code ShiftTypeValues} 한 곳에서 읽는다. "근무표 일정(앱에서 읽기 전용)"은 게시본 칸({@code roster_cells.schedule_id}, 빠진 칸 포함)이 가리키는가로
 * 읽는다.
 */
interface ScheduleShiftSides {

    /**
     * 일정의 근무 쪽 사실 — 개인 근무(값을 채운 것) 또는 그 일정을 가리키는 근무표. 둘 다 없으면 빈 값이다.
     *
     * @param rosterId 게시본 칸(빠진 칸 포함)이 이 일정을 가리키면 그 근무표
     */
    record Side(PersonalShift personal, UUID rosterId) {

        static final Side NONE = new Side(null, null);
    }

    /** 일정마다 근무 쪽 사실. 근무가 아닌 일정은 빠진다. 묶어 읽는다(근무 줄 한 번·칸 한 번·값 한 번). */
    Map<UUID, Side> shiftSides(Collection<UUID> scheduleIds);

    /**
     * 개인 근무 줄을 {@code shift}에 맞춘다(일정 행을 쓴 뒤, 같은 트랜잭션). 비어 있으면 개인 근무 줄을 지운다. 근무표 근무 줄은 건드리지 않는다 — 근무표
     * 게시가 쓴다.
     *
     * <ul>
     *   <li><b>성격이 근무가 아니면 근무 줄을 두지 않는다</b>(설계 7절 ScheduleShape) — 일정의 종류가 그 사람의 근무 종류가 아니면 지우고 비어 있는 값을
     *       돌려준다.
     *   <li>시간대가 바뀌거나 처음 넣으면 복사한 값과 같은 revision(지금 값, 아니면 이력)을 적는다. 시간대가 같으면 revision을 그대로 둔다 — 그 사이
     *       시간대를 고쳐도 지난 근무는 그대로다.
     *   <li>시간대 id가 비어 있으면(소속 없는 지운 시간대 — 복사값만 남았던 근무) 적힌 시간대·revision을 두고 근무 날만 맞춘다.
     *   <li>시간대나 날이 바뀌면 그 시간대 줄을 잠그고 같은 사람의 같은 날 살아 있는 근무를 먼저 본다(ShiftDayLock) — 있으면
     *       {@code ShiftAlreadyExistsException}. 마지막 지킴은 제약 트리거다.
     * </ul>
     *
     * @return 적힌 개인 근무(성격이 근무가 아니어서 지웠으면 비어 있다)
     */
    PersonalShift syncPersonalShift(UUID scheduleId, UUID ownerId, PersonalShift shift);

    /** 새 일정들의 개인 근무 줄을 한 번에 넣는다 — 시간대 줄을 차례로 잠그고 같은 날을 먼저 본다. 규칙은 {@link #syncPersonalShift}와 같다. */
    void insertPersonalShifts(List<NewShift> shifts);

    record NewShift(UUID scheduleId, UUID ownerId, PersonalShift shift) {}
}
