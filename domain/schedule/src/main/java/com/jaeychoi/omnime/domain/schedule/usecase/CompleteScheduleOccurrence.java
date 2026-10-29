package com.jaeychoi.omnime.domain.schedule.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;

import lombok.RequiredArgsConstructor;

/**
 * 한 회차를 해냈다고 적는다.
 *
 * <p><b>읽기 전용 일정에도 적을 수 있다.</b> 완료는 우리 쪽 기록이지 원본 일정을 고치는 일이 아니다 —
 * 밖으로 내보내지 않으므로 가져온 캘린더는 이 값을 알지 못한다. 막으면 네이버에서 온 예약을 할 일로
 * 쓰는 사람이 체크만 못 하게 된다.
 *
 * <p>같은 회차를 두 번 눌러도 성공이다. 두 번째가 실패로 떨어지면 앱이 "문제가 생겼어요"를 띄우는데,
 * 실제로는 원하던 상태가 되어 있다.
 *
 * <p><b>위를 끝냈으면 안에 있던 것도 끝난 것이다.</b> 일을 해내 놓고 하위 작업을 하나씩 더 눌러야 하면,
 * 남은 체크는 할 일이 아니라 치워야 할 자국이 된다. 하위 작업이 없는 일정에서는 아무 일도 없다. 반복 일정은 그
 * 회차의 체크만 채운다.
 *
 * <p><b>되돌릴 때는 따라오지 않는다</b>({@code UncompleteScheduleOccurrence}). 손으로 눌러 둔 체크를
 * 함께 지우면 그때까지 해낸 것이 사라진다 — 잘못 누른 완료 하나로 잃기에는 크다.
 */
@RequiredArgsConstructor
public class CompleteScheduleOccurrence {

    private final ScheduleRepository schedules;
    private final ScheduleCompletions completions;
    private final ScheduleSteps steps;
    private final ScheduleStepChecks checks;
    private final ScheduleOccurrenceOverrides overrides;
    private final Clock clock;

    /** 회차 날짜를 일정 자신의 시간대에서 센다. 사용자 시간대를 모르는 부르는 쪽(시험)의 길이다. */
    public void complete(UUID userId, UUID scheduleId, LocalDate occurredOn) {
        Schedule schedule = requireOwned(userId, scheduleId);
        complete(schedule, occurredOn, schedule.timezone());
    }

    /**
     * {@code zone}은 사용자 시간대다. 옮긴 회차를 옛 앱이 옮긴 날짜로 보내면 원래 날짜로 맞춰 적는다 — 완료 기록의 키는
     * 원래 날짜다({@link ScheduleOccurrenceOverrides#completionKey}).
     */
    public void complete(UUID userId, UUID scheduleId, LocalDate occurredOn, ZoneId zone) {
        complete(requireOwned(userId, scheduleId), occurredOn, zone);
    }

    private void complete(Schedule schedule, LocalDate occurredOn, ZoneId zone) {
        Instant now = clock.instant();
        LocalDate key = overrides.completionKey(schedule, zone, occurredOn);
        completions.complete(schedule.id(), key, now);
        checkOffEveryStep(schedule, key, now);
    }

    /**
     * 이미 눌러 둔 것은 그대로 둔다 — 해낸 시각을 지금으로 덮으면 언제 했는지가 사라진다.
     *
     * <p><b>반복 일정은 그 회차의 단계만 체크한다.</b> 목록은 계열이 함께 쓰지만 체크는 회차마다다 — 예전에는 한 회차를
     * 완료하면 모든 회차의 단계가 체크됐다.
     */
    private void checkOffEveryStep(Schedule schedule, LocalDate key, Instant now) {
        boolean recurring = schedule.recurrence() != ScheduleRecurrence.NONE;
        for (ScheduleStep step : steps.of(schedule.id())) {
            if (recurring) {
                checks.check(schedule.id(), step.id(), key, now);
            } else if (!step.isDone()) {
                steps.setDone(schedule.id(), step.id(), now);
            }
        }
    }

    private Schedule requireOwned(UUID userId, UUID scheduleId) {
        return schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId))
                .requireUserWritable();
    }
}
