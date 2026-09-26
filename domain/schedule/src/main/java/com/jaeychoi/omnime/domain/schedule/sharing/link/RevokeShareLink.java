package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Clock;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;

import lombok.RequiredArgsConstructor;

/**
 * 링크를 끈다. 소유자만. 이미 꺼진 링크를 다시 꺼도 성공이다. 끈 링크로 이미 들어온 사람은 그대로 남는다 — 사람을 빼는 것은
 * 따로 한다.
 */
@RequiredArgsConstructor
public class RevokeShareLink {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final Clock clock;

    public void revoke(UUID userId, UUID scheduleId, UUID linkId) {
        access.of(userId, scheduleId).requireOwner();
        links.locked(scheduleId, locked -> {
                    locked.link(linkId).orElseThrow(ShareLinkNotFoundException::new);
                    return locked.revoke(linkId, clock.instant());
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}
