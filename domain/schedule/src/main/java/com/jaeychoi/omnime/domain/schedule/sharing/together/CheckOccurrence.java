package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.CompleteScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.UncompleteScheduleOccurrence;

import lombok.RequiredArgsConstructor;

/**
 * 앱의 체크와 풀기. 함께하는 챌린지면 <b>누른 사람의</b> 체크이고 모두 해냈을 때만 완료다. 그 밖(혼자 하는 챌린지·할 일·기본
 * 일정)은 지금처럼 누르면 완료다 — 공유 할 일은 한 사람이 체크하면 모두 완료다(2026-09-26 결정).
 *
 * <p>{@code ownerId}로 일정을 찾는다. 권한은 앞문({@code EditSharedSchedule.check})이 이미 봤다.
 */
@RequiredArgsConstructor
public class CheckOccurrence {

    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final CompleteScheduleOccurrence completeOccurrence;
    private final UncompleteScheduleOccurrence uncompleteOccurrence;
    private final TogetherChallenges together;

    public void check(UUID ownerId, UUID scheduleId, LocalDate date, ZoneId zone, UUID actor) {
        Schedule schedule = find(ownerId, scheduleId);
        if (together.isTogether(schedule)) {
            together.check(schedule, overrides.completionKey(schedule, zone, date), actor);
        } else {
            completeOccurrence.complete(ownerId, scheduleId, date, zone);
        }
    }

    public void uncheck(UUID ownerId, UUID scheduleId, LocalDate date, ZoneId zone, UUID actor) {
        Schedule schedule = find(ownerId, scheduleId);
        if (together.isTogether(schedule)) {
            together.uncheck(schedule, overrides.completionKey(schedule, zone, date), actor);
        } else {
            uncompleteOccurrence.uncomplete(ownerId, scheduleId, date, zone);
        }
    }

    private Schedule find(UUID ownerId, UUID scheduleId) {
        return schedules
                .findByIdAndUserId(scheduleId, ownerId)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}
