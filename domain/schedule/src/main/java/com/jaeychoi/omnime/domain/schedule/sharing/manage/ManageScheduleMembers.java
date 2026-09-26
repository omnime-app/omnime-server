package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowances;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;

/**
 * 소유자가 함께하는 사람의 자리를 바꾸거나 뺀다. 링크 참여와 같은 일정 행 잠금 안에서 한다 — 빼는 순간 들어오는 사람과 자리 수가
 * 어긋나지 않게. 뺀 사람은 켜진 링크가 있으면 다시 들어올 수 있다.
 */
public class ManageScheduleMembers {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final SharingAllowances allowances;
    private final AfterSomeoneLeft afterLeaving;

    public ManageScheduleMembers(
            ResolveScheduleAccess access,
            ShareLinks links,
            SharingAllowances allowances,
            AfterSomeoneLeft afterLeaving) {
        this.access = access;
        this.links = links;
        this.allowances = allowances;
        this.afterLeaving = afterLeaving;
    }

    public ManageScheduleMembers(ResolveScheduleAccess access, ShareLinks links, SharingAllowances allowances) {
        this(access, links, allowances, AfterSomeoneLeft.nothing());
    }

    /**
     * 자리는 링크가 내어 줄 수 있는 자리와 같은 목록에서 고른다(요금제가 정한다). 가린 칸은 바꾸지 않는다 — 들어올 때 받은 그대로다.
     *
     * @throws ScheduleMemberNotFoundException 함께하는 사람이 아니다(소유자 포함)
     * @throws com.jaeychoi.omnime.support.common.PlanLimitExceededException 요금제가 허락하지 않는 자리다(402)
     */
    public void changeRole(UUID userId, UUID scheduleId, UUID memberId, ScheduleRole role) {
        UUID ownerId = access.of(userId, scheduleId).requireOwner().ownerId();
        if (role == ScheduleRole.OWNER) {
            throw new IllegalArgumentException("the owner's place cannot be handed over");
        }
        allowances.of(ownerId).requireRole(role);
        boolean changed = links.locked(scheduleId, locked -> locked.changeMemberRole(memberId, role))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        if (!changed) {
            throw new ScheduleMemberNotFoundException(scheduleId, memberId);
        }
        afterLeaving.settle(ownerId, scheduleId);
    }

    /** 이미 빠졌으면 성공이다 — 두 기기에서 같은 사람을 빼는 일이 흔하다. 소유자는 뺄 수 없다(404). */
    public void remove(UUID userId, UUID scheduleId, UUID memberId) {
        UUID ownerId = access.of(userId, scheduleId).requireOwner().ownerId();
        if (ownerId.equals(memberId)) {
            throw new ScheduleMemberNotFoundException(scheduleId, memberId);
        }
        links.locked(scheduleId, locked -> locked.removeMember(memberId))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        afterLeaving.settle(ownerId, scheduleId);
    }
}
