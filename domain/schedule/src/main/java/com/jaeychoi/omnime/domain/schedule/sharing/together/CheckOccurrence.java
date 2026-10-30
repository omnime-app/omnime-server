package com.jaeychoi.omnime.domain.schedule.sharing.together;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.CompleteScheduleOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.UncompleteScheduleOccurrence;

/**
 * 앱의 체크와 풀기. 함께하는 챌린지면 <b>누른 사람의</b> 체크이고 모두 해냈을 때만 완료다. 그 밖(혼자 하는 챌린지·할 일·기본
 * 일정)은 지금처럼 누르면 완료다 — 공유 할 일은 한 사람이 체크하면 모두 완료다(2026-09-26 결정).
 *
 * <p>{@code ownerId}로 일정을 찾는다. 권한은 앞문({@code EditSharedSchedule.check})이 이미 봤다.
 */
public class CheckOccurrence {

    private final ScheduleRepository schedules;
    private final ScheduleOccurrenceOverrides overrides;
    private final CompleteScheduleOccurrence completeOccurrence;
    private final UncompleteScheduleOccurrence uncompleteOccurrence;
    private final TogetherChallenges together;
    /** 해냈는지 읽는 자리. 없으면(시험) {@link #doneOn}이 모른다고 답한다. */
    private final ScheduleCompletions completions;

    public CheckOccurrence(
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides overrides,
            CompleteScheduleOccurrence completeOccurrence,
            UncompleteScheduleOccurrence uncompleteOccurrence,
            TogetherChallenges together) {
        this(schedules, overrides, completeOccurrence, uncompleteOccurrence, together, null);
    }

    public CheckOccurrence(
            ScheduleRepository schedules,
            ScheduleOccurrenceOverrides overrides,
            CompleteScheduleOccurrence completeOccurrence,
            UncompleteScheduleOccurrence uncompleteOccurrence,
            TogetherChallenges together,
            ScheduleCompletions completions) {
        this.schedules = schedules;
        this.overrides = overrides;
        this.completeOccurrence = completeOccurrence;
        this.uncompleteOccurrence = uncompleteOccurrence;
        this.together = together;
        this.completions = completions;
    }

    /**
     * 그 회차를 이미 해냈는가 — 앱의 체크가 적는 같은 기록(원래 날짜 키)을 읽는다. 함께하는 챌린지는 사람마다의 체크라 여기서 답하지
     * 않는다(비어 있다). 권한은 부르는 쪽이 이미 봤다.
     */
    public Optional<Boolean> doneOn(UUID ownerId, UUID scheduleId, LocalDate date, ZoneId zone) {
        Schedule schedule = find(ownerId, scheduleId);
        if (completions == null || together.isTogether(schedule)) {
            return Optional.empty();
        }
        LocalDate key = overrides.completionKey(schedule, zone, date);
        return Optional.of(completions
                .datesIn(List.of(scheduleId), key, key)
                .getOrDefault(scheduleId, List.of())
                .contains(key));
    }

    /** 체크가 사람마다인가 — 함께하는 챌린지다. 아니면 한 사람의 체크가 모두의 완료다. 권한은 부르는 쪽이 이미 봤다. */
    public boolean perPerson(UUID ownerId, UUID scheduleId) {
        return together.isTogether(find(ownerId, scheduleId));
    }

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
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId))
                .requireUserWritable();
    }
}
