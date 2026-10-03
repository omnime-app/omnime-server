package com.jaeychoi.omnime.domain.team.join;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.Teams;

import lombok.RequiredArgsConstructor;

/** 신청한 사람이 자기 가입 신청을 취소한다. 못 들어오는 사람으로 적지 않는다 — 다시 신청할 수 있다. */
@RequiredArgsConstructor
public class CancelJoinRequest {

    private final Teams teams;
    private final Clock clock;

    /** @throws TeamJoinRequestNotFoundException 내 기다리는 신청이 아니다(404) */
    public void cancel(UUID userId, UUID requestId) {
        TeamJoinRequest found = teams.findRequest(requestId)
                .filter(request -> request.userId().equals(userId))
                .orElseThrow(() -> new TeamJoinRequestNotFoundException(requestId));
        Instant now = clock.instant();
        boolean canceled = teams.locked(
                        found.teamId(),
                        List.of(userId),
                        locked -> locked.decide(requestId, JoinRequestStatus.CANCELED, userId, now))
                .orElse(false);
        if (!canceled) {
            throw new TeamJoinRequestNotFoundException(requestId);
        }
    }
}
