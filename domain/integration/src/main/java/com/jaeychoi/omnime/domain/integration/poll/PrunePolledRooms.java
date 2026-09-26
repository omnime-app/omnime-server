package com.jaeychoi.omnime.domain.integration.poll;

import java.time.Clock;
import java.time.Duration;

import lombok.RequiredArgsConstructor;

/**
 * 오래 본 적 없는 글의 지문을 지운다. 방마다 글이 쌓이는 만큼 지문도 쌓이므로 기한을 둔다 — 그보다 오래된
 * 글을 고치면 새 글로 오고, 비슷한 일정 판정이 같은 일정을 두 번 만드는 것을 막는다.
 */
@RequiredArgsConstructor
public class PrunePolledRooms {

    private final PolledRoomRepository rooms;
    private final Duration seenRetention;
    private final Clock clock;

    public int prune() {
        return rooms.forgetSeenBefore(clock.instant().minus(seenRetention));
    }
}
