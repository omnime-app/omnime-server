package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Clock;
import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

import lombok.RequiredArgsConstructor;

/**
 * 켜진 링크가 내어 주는 자리를 바꾼다. 소유자만. <b>주소·QR은 그대로</b>라 이미 보낸 QR을 다시 보낼 필요가 없고, 바뀐 자리는
 * 이제부터 들어오는 사람에게만 간다 — 이미 들어온 사람의 자리는 사람마다 따로 바꾼다.
 */
@RequiredArgsConstructor
public class ChangeShareLinkRole {

    private final ResolveScheduleAccess access;
    private final ShareLinks links;
    private final Clock clock;

    /**
     * @throws ShareLinkNotFoundException 이 일정의 링크가 아니다
     * @throws ShareLinkGoneException 꺼졌거나 끝난 링크다 — 바꿀 까닭이 없다
     */
    public IssuedShareLink change(UUID userId, UUID scheduleId, UUID linkId, ScheduleRole role) {
        access.of(userId, scheduleId).requireOwner();
        if (role == ScheduleRole.OWNER) {
            throw new IllegalArgumentException("a link cannot hand out the owner's place");
        }
        Instant now = clock.instant();
        return links.locked(scheduleId, locked -> {
                    locked.link(linkId)
                            .orElseThrow(ShareLinkNotFoundException::new)
                            .requireLive(now);
                    locked.changeRole(linkId, role);
                    return locked.liveLinks(now).stream()
                            .filter(issued -> issued.link().id().equals(linkId))
                            .findFirst()
                            .orElseThrow(ShareLinkNotFoundException::new);
                })
                .orElseThrow(() -> new ScheduleNotFoundException(scheduleId));
    }
}
