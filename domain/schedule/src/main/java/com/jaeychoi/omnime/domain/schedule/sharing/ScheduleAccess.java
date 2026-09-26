package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.UUID;

/**
 * 누가 어느 일정에 어떤 자리로 닿는지. 함께하는 사람의 쓰기는 소유자의 일정을 고치는 일이라, 기존 쓰기 유스케이스는
 * {@link #ownerId()}로 부른다 — 소유자 기준으로 짠 조회·잠금이 그대로 쓰인다.
 */
public record ScheduleAccess(UUID scheduleId, UUID ownerId, ScheduleRole role) {

    public boolean isOwner() {
        return role.isOwner();
    }

    /** @throws SchedulePermissionDeniedException 보기만 가능하거나 체크만 가능하다 */
    public ScheduleAccess requireEdit() {
        if (!role.canEdit()) {
            throw new SchedulePermissionDeniedException(
                    scheduleId,
                    role == ScheduleRole.CHECKER
                            ? SchedulePermissionDeniedException.Reason.CHECK_ONLY
                            : SchedulePermissionDeniedException.Reason.VIEW_ONLY);
        }
        return this;
    }

    /** 완료·하위 작업 체크. @throws SchedulePermissionDeniedException 보기만 가능하다 */
    public ScheduleAccess requireCheck() {
        if (!role.canCheck()) {
            throw new SchedulePermissionDeniedException(scheduleId, SchedulePermissionDeniedException.Reason.VIEW_ONLY);
        }
        return this;
    }

    /** @throws SchedulePermissionDeniedException 소유자가 아니다 */
    public ScheduleAccess requireOwner() {
        if (!role.isOwner()) {
            throw new SchedulePermissionDeniedException(
                    scheduleId, SchedulePermissionDeniedException.Reason.OWNER_ONLY);
        }
        return this;
    }
}
