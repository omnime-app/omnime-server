package com.jaeychoi.omnime.domain.schedule.sharing.manage;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinks;

import lombok.RequiredArgsConstructor;

/**
 * 공유를 멈춘다 — 켜진 링크를 전부 끄고 함께하는 사람을 전부 뺀다. 소유자의 일정은 그대로 남는다. 멈춘 일정은 공유 중인 일정
 * 수에서 빠져 새 일정을 공유할 자리가 생긴다. 이미 멈춘 일정을 다시 멈춰도 성공이다.
 */
@RequiredArgsConstructor
public class StopSharing {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final Clock clock;

    public void stop(UUID userId, UUID scheduleId) {
        access.of(userId, scheduleId).requireOwner();
        links.locked(scheduleId, locked -> locked.stopSharing(clock.instant()))
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}
