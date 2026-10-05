package com.jaeychoi.omnime.domain.schedule.team.respond;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.TeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;

import lombok.RequiredArgsConstructor;

/**
 * 참여 신청과 신청 취소({@code POST|DELETE /v1/schedules/{id}/team/apply}). 신청은 신청 가능 자리({@link MyPlace#CAN_APPLY})에서만
 * 된다 — 거절된 신청은 다시 낼 수 없고, 스스로 취소했거나 나갔거나 닫힌 신청은 다시 낼 수 있다. 신청은 사람마다 한 줄이라 다시 내면
 * 같은 줄이 기다림으로 돌아간다. 신청은 일정 주인에게 알린다(취소는 알리지 않는다). 신청하면 관심 없음은 풀린다
 * ({@link DismissTeamSchedule}) — 신청을 취소해도 다시 두지 않는다.
 *
 * <p><b>지난 일정에는 신청하지 못한다.</b> 닫힌(만료된) 신청도 일정이 끝나지 않았을 때만 다시 낸다. 반복 일정은 반복이 끝나지 않았으면
 * 지나지 않은 것이다.
 */
@RequiredArgsConstructor
public class ApplyToTeamSchedule {

    private final ResolveScheduleAccess access;
    private final ScheduleRepository schedules;
    private final ShareLinks links;
    private final TeamScheduleRecords records;
    private final TeamDirectory teams;
    private final TeamScheduleEvents events;
    private final Clock clock;

    /**
     * @return 신청한 뒤의 자리({@link MyPlace#APPLIED})
     * @throws ScheduleNotFoundException 모임 일정이 아니거나 보이지 않는다(404)
     * @throws com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException 끝난 모임의 일정이다(403)
     * @throws TeamScheduleApplyNotAllowedException 신청 가능 자리가 아니거나 일정이 지났다(409)
     */
    public MyPlace apply(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireWritable();
        Schedule schedule = schedules
                .findByIdAndUserId(scheduleId, granted.ownerId())
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    LockedPlace current = LockedPlace.of(locked, userId, records, teams);
                    if (current.place() == MyPlace.APPLIED) {
                        return MyPlace.APPLIED;
                    }
                    if (current.place() != MyPlace.CAN_APPLY) {
                        throw new TeamScheduleApplyNotAllowedException(scheduleId, "place is " + current.place());
                    }
                    if (isOver(schedule, now)) {
                        throw new TeamScheduleApplyNotAllowedException(scheduleId, "the schedule is over");
                    }
                    Optional<TeamScheduleRequest> earlier = current.request(TeamRequestKind.APPLY);
                    TeamScheduleRequest application = earlier.map(found -> found.reopened(now))
                            .orElseGet(() ->
                                    TeamScheduleRequest.pending(scheduleId, userId, TeamRequestKind.APPLY, null, now));
                    records.save(application);
                    records.undismiss(scheduleId, userId);
                    events.applied(current.team(), application);
                    return MyPlace.APPLIED;
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    /**
     * 기다리는 신청을 취소한다. 이미 취소했으면 그대로 성공이다.
     *
     * @return 취소한 뒤의 자리(대개 {@link MyPlace#CAN_APPLY})
     * @throws TeamScheduleApplyNotAllowedException 기다리는 신청이 없다(409)
     */
    public MyPlace cancel(UUID userId, UUID scheduleId) {
        access.of(userId, scheduleId).requireWritable();
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    LockedPlace current = LockedPlace.of(locked, userId, records, teams);
                    Optional<TeamScheduleRequest> application = current.request(TeamRequestKind.APPLY);
                    if (current.place() != MyPlace.APPLIED) {
                        if (application
                                .map(found -> found.status() == TeamRequestStatus.CANCELED)
                                .orElse(false)) {
                            return current.place();
                        }
                        throw new TeamScheduleApplyNotAllowedException(scheduleId, "no pending application");
                    }
                    records.save(application.orElseThrow().decided(TeamRequestStatus.CANCELED, userId, now));
                    return LockedPlace.of(locked, userId, records, teams).place();
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }

    /** 일정이 다 지났나 — 한 번이면 끝(없으면 시작)이 지났고, 반복이면 반복 끝이 있고 그것이 지났다. */
    static boolean isOver(Schedule schedule, Instant now) {
        if (schedule.recurrence() != ScheduleRecurrence.NONE) {
            return schedule.recurrenceEndAt() != null
                    && schedule.recurrenceEndAt().toInstant().isBefore(now);
        }
        return (schedule.endAt() == null ? schedule.startAt() : schedule.endAt())
                .toInstant()
                .isBefore(now);
    }
}
