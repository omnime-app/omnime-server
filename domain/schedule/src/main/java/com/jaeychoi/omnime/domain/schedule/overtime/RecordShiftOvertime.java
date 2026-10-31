package com.jaeychoi.omnime.domain.schedule.overtime;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;

/**
 * 근무에 연장을 남기고 지운다(연장 기획 2026-10-31). <b>누가 남길 수 있나는 여기서 막는다</b> — 앱이 버튼을 감추는 것에 기대지 않는다.
 *
 * <ul>
 *   <li>개인 근무(근무 종류의 시간대를 복사한 일정, {@link Schedule#personalShift})는 그 일정 주인만.
 *   <li>모임 근무(근무표가 만든 일정, {@link Schedule#isShift})는 그 근무에 배정된 멤버 본인만. 배정 한 칸 = 그 멤버 한 사람만의 모임 일정
 *       하나이고 그 멤버가 일정 주인이다(근무표 서버 설계 4절 A) — 모임장·다른 멤버는 주인이 아니라 막힌다.
 *   <li>그 밖의 일정, 남의 일정, 지운 일정은 막는다. 남의 일정은 없는 일정과 똑같이 404다(id가 있다는 것을 알리지 않는다).
 * </ul>
 *
 * 끝점·근무 종료 알림·합계는 다음 PR이 이것을 부른다.
 */
public class RecordShiftOvertime {

    private final ScheduleRepository schedules;
    private final ShiftOvertimes overtimes;
    private final Clock clock;

    public RecordShiftOvertime(ScheduleRepository schedules, ShiftOvertimes overtimes, Clock clock) {
        this.schedules = schedules;
        this.overtimes = overtimes;
        this.clock = clock;
    }

    /**
     * @throws ScheduleNotFoundException 없거나 지웠거나 남의 일정이다(모임 근무면 배정된 멤버가 아니다)
     * @throws NotAShiftException 근무가 아니다
     */
    public ShiftOvertime record(UUID userId, UUID scheduleId, ShiftOvertime overtime) {
        requireMyShift(userId, scheduleId);
        overtimes.put(scheduleId, userId, overtime, clock.instant());
        return overtime;
    }

    /** 지운다. 없었어도 성공이다. 막는 규칙은 {@link #record}와 같다. */
    public void clear(UUID userId, UUID scheduleId) {
        requireMyShift(userId, scheduleId);
        overtimes.remove(scheduleId, userId);
    }

    /** 내 연장. 막는 규칙은 {@link #record}와 같다. */
    public Optional<ShiftOvertime> mine(UUID userId, UUID scheduleId) {
        requireMyShift(userId, scheduleId);
        return overtimes.find(scheduleId, userId);
    }

    private Schedule requireMyShift(UUID userId, UUID scheduleId) {
        Schedule schedule = schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        if (schedule.personalShift() == null && !schedule.isShift()) {
            throw new NotAShiftException(scheduleId);
        }
        return schedule;
    }
}
