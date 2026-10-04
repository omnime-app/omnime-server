package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;

/**
 * 앱의 일정 삭제(DELETE /v1/schedules/{id}). 소유자에게는 삭제이고 — 함께하는 사람들의 달력에서도 사라진다 — 함께하는
 * 사람에게는 <b>나가기</b>다. 일정은 다른 사람에게 그대로 남는다.
 *
 * <p>멤버의 삭제를 403으로 막지 않고 나가기로 받는 이유는 옛 앱이다(결정 2026-09-25). 옛 앱은 공유를 몰라 삭제만 부를 수
 * 있는데, 막으면 "지웠는데 안 지워진다"가 되고, 나가기로 받으면 그 사람 달력에서 사라진다 — 사람이 바란 결과와 같다.
 */
public class DeleteOrLeaveSchedule {

    private final ResolveScheduleAccess access;
    private final DeleteSchedule deleteSchedule;
    private final ScheduleMembers members;
    private final AfterSomeoneLeft afterLeaving;

    public DeleteOrLeaveSchedule(
            ResolveScheduleAccess access,
            DeleteSchedule deleteSchedule,
            ScheduleMembers members,
            AfterSomeoneLeft afterLeaving) {
        this.access = access;
        this.deleteSchedule = deleteSchedule;
        this.members = members;
        this.afterLeaving = afterLeaving;
    }

    public DeleteOrLeaveSchedule(ResolveScheduleAccess access, DeleteSchedule deleteSchedule, ScheduleMembers members) {
        this(access, deleteSchedule, members, AfterSomeoneLeft.nothing());
    }

    /**
     * 끝난 모임의 일정은 소유자도 지우지 못한다(403 {@code SCHEDULE_READ_ONLY}). 멤버 줄 없이 보는 모임 일정의 자리는 나갈 곳이
     * 없어 403 {@code SCHEDULE_VIEW_ONLY}다.
     */
    public void delete(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        if (granted.isOwner()) {
            granted.requireWritable();
            deleteSchedule.delete(userId, scheduleId);
        } else {
            requireMemberRow(granted);
            members.remove(scheduleId, userId);
            afterLeaving.settle(granted.ownerId(), scheduleId);
        }
    }

    /** 나가기. 소유자는 나갈 수 없다(409) — 소유자에게 그것은 삭제다. */
    public void leave(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId);
        if (granted.isOwner()) {
            throw new OwnerCannotLeaveScheduleException(scheduleId);
        }
        requireMemberRow(granted);
        members.remove(scheduleId, userId);
        afterLeaving.settle(granted.ownerId(), scheduleId);
    }

    private static void requireMemberRow(ScheduleAccess granted) {
        if (granted.isTeamVisitor()) {
            throw new SchedulePermissionDeniedException(
                    granted.scheduleId(), SchedulePermissionDeniedException.Reason.VIEW_ONLY);
        }
    }
}
