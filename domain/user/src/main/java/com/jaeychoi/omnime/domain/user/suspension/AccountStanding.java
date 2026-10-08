package com.jaeychoi.omnime.domain.user.suspension;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.user.account.UserRepository;

import lombok.RequiredArgsConstructor;

/**
 * 계정이 지금 요청을 받을 수 있는가 — 없거나 탈퇴했는지, 정지됐는지. 요청마다 보는 필터와 푸시 발송이 같은 판정을 쓴다. 탈퇴 판정은
 * {@link UserRepository#findById}에 맡긴다({@code deleted_at IS NULL}을 거는 유일한 자리다).
 */
@RequiredArgsConstructor
public class AccountStanding {

    private final UserRepository users;
    private final UserSuspensions suspensions;
    private final Clock clock;

    public Standing of(UUID userId) {
        if (users.findById(userId).isEmpty()) {
            return new Standing.Gone();
        }
        Instant now = clock.instant();
        Optional<UserSuspension> suspension = suspensions.of(userId).filter(found -> found.activeAt(now));
        return suspension
                .<Standing>map(found -> new Standing.Suspended(Optional.ofNullable(found.suspendedUntil())))
                .orElseGet(Standing.Active::new);
    }

    /** 계정의 지금 모습. */
    public sealed interface Standing {

        default boolean active() {
            return this instanceof Active;
        }

        record Active() implements Standing {}

        /** 없는 계정이거나 탈퇴했다. */
        record Gone() implements Standing {}

        /** @param until 풀리는 때. 비어 있으면 운영자가 풀 때까지다 */
        record Suspended(Optional<Instant> until) implements Standing {}
    }
}
