package com.jaeychoi.omnime.domain.schedule.sharing;

import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.team.MyPlace;

/**
 * 누가 어느 일정에 어떤 자리로 닿는지. 함께하는 사람의 쓰기는 소유자의 일정을 고치는 일이라, 기존 쓰기 유스케이스는
 * {@link #ownerId()}로 부른다 — 소유자 기준으로 짠 조회·잠금이 그대로 쓰인다.
 *
 * @param readOnly 끝난 모임의 일정이거나 근무라 자리와 상관없이 보기만이다. 쓰기는 403 {@code SCHEDULE_READ_ONLY}다
 * @param teamPlace 모임 일정이면 이 사람의 자리. 모임 일정이 아니면 비어 있다
 * @param shift 끝나지 않은 모임의 근무다 — 내용은 보기만({@code readOnly})이지만 자기 알림은 바꾼다(2026-10-31 사용자). 끝난 모임의
 *     근무는 끝난 모임의 일정처럼 보기만이라 아니다
 */
public record ScheduleAccess(
        UUID scheduleId,
        UUID ownerId,
        ScheduleRole role,
        boolean readOnly,
        Optional<MyPlace> teamPlace,
        boolean shift) {

    public ScheduleAccess {
        teamPlace = teamPlace == null ? Optional.empty() : teamPlace;
    }

    /** 근무가 아닌 일정의 자리. */
    public ScheduleAccess(
            UUID scheduleId, UUID ownerId, ScheduleRole role, boolean readOnly, Optional<MyPlace> teamPlace) {
        this(scheduleId, ownerId, role, readOnly, teamPlace, false);
    }

    /** 모임 일정이 아닌 일정의 자리. */
    public ScheduleAccess(UUID scheduleId, UUID ownerId, ScheduleRole role) {
        this(scheduleId, ownerId, role, false, Optional.empty());
    }

    public boolean isOwner() {
        return role.isOwner();
    }

    /** 내용을 바꿀 수 있나 — 편집 자리이고 끝난 모임의 일정이 아니다. */
    public boolean canEdit() {
        return role.canEdit() && !readOnly;
    }

    /**
     * 멤버 줄 없이 상세만 보는 모임 일정의 자리인가(요청받음·신청 가능 등). 이 사람에게는 알림·가린 칸이 없고 목록에 들지 않는다.
     */
    public boolean isTeamVisitor() {
        return teamPlace.map(place -> !place.inCalendar()).orElse(false);
    }

    /**
     * 이 모임 일정에서 <b>자기 알림</b>을 바꿀 수 있나 — 만든 사람과 참여자다. "참여자도 수정할 수 있어요"가 꺼져 있어도 된다: 앱의 수정
     * ({@link UpdateSharedSchedule})이 알림을 그 사람의 멤버 줄에 적는 자리와 같다. 요청받음·신청 가능 같은 자리({@link #isTeamVisitor})는
     * 멤버 줄이 없어 못 하고, 끝난 모임의 일정은 보기만이다(2026-10-29 결정). 모임 일정이 아니면 아니다.
     *
     * <p>근무({@link #shift})는 내용이 보기만이어도 자기 알림은 바꾼다 — 앱의 수정이 근무의 알림만은 받는 것과 같다(2026-10-31 사용자).
     */
    public boolean canChangeOwnTeamReminders() {
        return (!readOnly || shift) && teamPlace.map(MyPlace::inCalendar).orElse(false);
    }

    /** @throws SchedulePermissionDeniedException 끝난 모임의 일정이다 */
    public ScheduleAccess requireWritable() {
        if (readOnly) {
            throw new SchedulePermissionDeniedException(scheduleId, SchedulePermissionDeniedException.Reason.READ_ONLY);
        }
        return this;
    }

    /** @throws SchedulePermissionDeniedException 끝난 모임의 일정이거나, 보기만 가능하거나 체크만 가능하다 */
    public ScheduleAccess requireEdit() {
        requireWritable();
        if (!role.canEdit()) {
            throw new SchedulePermissionDeniedException(
                    scheduleId,
                    role == ScheduleRole.CHECKER
                            ? SchedulePermissionDeniedException.Reason.CHECK_ONLY
                            : SchedulePermissionDeniedException.Reason.VIEW_ONLY);
        }
        return this;
    }

    /** 완료·하위 작업 체크. @throws SchedulePermissionDeniedException 끝난 모임의 일정이거나 보기만 가능하다 */
    public ScheduleAccess requireCheck() {
        requireWritable();
        if (!role.canCheck()) {
            throw new SchedulePermissionDeniedException(scheduleId, SchedulePermissionDeniedException.Reason.VIEW_ONLY);
        }
        return this;
    }

    /** @throws SchedulePermissionDeniedException 끝난 모임의 일정이거나 소유자가 아니다 */
    public ScheduleAccess requireOwner() {
        requireWritable();
        if (!role.isOwner()) {
            throw new SchedulePermissionDeniedException(
                    scheduleId, SchedulePermissionDeniedException.Reason.OWNER_ONLY);
        }
        return this;
    }
}
