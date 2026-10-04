package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.link.LockedSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleNotShareableException;

/**
 * 공유를 멈춘다 — 이 일정의 링크를 전부 지우고 함께하는 사람을 전부 뺀다. 소유자의 일정은 그대로 남는다. 멈춘 일정은 공유 중인
 * 일정 수에서 빠져 새 일정을 공유할 자리가 생긴다. 이미 멈춘 일정을 다시 멈춰도 성공이다.
 *
 * <p><b>링크는 끄지 않고 곧바로 지운다</b>(2026-09-26 결정). 링크 하나 끄기·내 링크 모두 끄기는 꺼 두고 7일 뒤 정리 작업이 지우지만,
 * 멈춘 일정의 링크는 다시 보여 줄 까닭이 없다. 이미 보낸 링크를 열면 404 {@code SHARE_LINK_NOT_FOUND}이고 앱은 "기간이 끝났거나
 * 쓸 수 없는 링크예요"를 띄운다.
 */
public class StopSharing {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final AfterSomeoneLeft afterLeaving;

    public StopSharing(ResolveScheduleAccess access, ShareLinks links, AfterSomeoneLeft afterLeaving) {
        this.access = access;
        this.links = links;
        this.afterLeaving = afterLeaving;
    }

    public StopSharing(ResolveScheduleAccess access, ShareLinks links) {
        this(access, links, AfterSomeoneLeft.nothing());
    }

    /** @throws TeamScheduleNotShareableException 모임 일정이다(409) — 멈추면 모임의 참여자가 모두 빠진다 */
    public void stop(UUID userId, UUID scheduleId) {
        ScheduleAccess granted = access.of(userId, scheduleId).requireOwner();
        if (granted.teamPlace().isPresent()) {
            throw new TeamScheduleNotShareableException(scheduleId);
        }
        UUID ownerId = granted.ownerId();
        links.locked(scheduleId, LockedSharing::stopSharing)
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
        afterLeaving.settle(ownerId, scheduleId);
    }
}
