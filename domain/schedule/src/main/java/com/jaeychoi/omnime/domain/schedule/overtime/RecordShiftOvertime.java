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
 * <p>언제든 남긴다 — 근무가 끝나기 전에 남긴 것은 "연장 예정"이고 끝난 뒤에는 그냥 "연장"이다(Q3). 예정인지는 근무 끝 시각과 지금으로만
 * 가르고 따로 칸을 두지 않는다. 끝점({@code ShiftOvertimeController})과 근무 종료 알림의 버튼이 이것을 부른다.
 */
public class RecordShiftOvertime {

    private final ScheduleRepository schedules;
    private final ShiftOvertimes overtimes;
    private final ShiftOvertimeAsks asks;
    private final Clock clock;

    public RecordShiftOvertime(
            ScheduleRepository schedules, ShiftOvertimes overtimes, ShiftOvertimeAsks asks, Clock clock) {
        this.schedules = schedules;
        this.overtimes = overtimes;
        this.asks = asks;
        this.clock = clock;
    }

    /** 근무 종료 알림의 답을 모르는 조립(시험). */
    public RecordShiftOvertime(ScheduleRepository schedules, ShiftOvertimes overtimes, Clock clock) {
        this(schedules, overtimes, ShiftOvertimeAsks.NONE, clock);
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

    /**
     * 근무 종료 알림에서 앱을 열지 않고 누른 답을 남긴다. 그 뒤로 이 근무에는 다시 묻지 않는다. 같은 답을 두 번 보내도 결과가 같다.
     *
     * <ul>
     *   <li>{@link ShiftOvertimeAnswer#NONE}([안 했어요]) — 연장을 건드리지 않는다. 그사이 연장을 남겼으면 그 기록이 이긴다.
     *   <li>{@link ShiftOvertimeAnswer#AS_PLANNED}([예정대로 기록]) — 알림이 보여 준 예정 길이({@code plannedMinutes})를 지금 예정과 맞춰
     *       본다. 다르거나 예정이 없어졌으면 받지 않는다. 같으면 예정이 그대로 기록이다(연장 줄은 그대로).
     * </ul>
     *
     * @throws ShiftOvertimePlanChangedException 예정이 알림 뒤에 바뀌었거나 없어졌다
     * @throws InvalidShiftOvertimeException 예정대로인데 본 예정 길이를 보내지 않았다
     */
    public void answer(UUID userId, UUID scheduleId, ShiftOvertimeAnswer answer, Integer plannedMinutes) {
        if (answer == null) {
            throw new InvalidShiftOvertimeException("answer is required");
        }
        requireMyShift(userId, scheduleId);
        if (answer == ShiftOvertimeAnswer.AS_PLANNED) {
            if (plannedMinutes == null) {
                throw new InvalidShiftOvertimeException("plannedMinutes is required to record as planned");
            }
            ShiftOvertime planned = overtimes
                    .find(scheduleId, userId)
                    .orElseThrow(() -> new ShiftOvertimePlanChangedException(scheduleId));
            if (planned.minutes() != plannedMinutes) {
                throw new ShiftOvertimePlanChangedException(scheduleId);
            }
        }
        asks.answer(scheduleId, userId, answer, clock.instant());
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
