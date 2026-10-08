package com.jaeychoi.omnime.domain.admin.suspension;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/** 정지를 걸고 푸는 자리({@code users.suspended_*}). 탈퇴한 사람에게는 걸지 않는다. */
public interface AdminUserSuspensions {

    /** 정지를 건다(이미 걸려 있으면 새 값으로 갈아 끼운다). 없거나 탈퇴한 사람이면 거짓. */
    boolean suspend(UUID userId, Instant at, Instant until, String reason);

    /** 정지를 푼다. 걸려 있지 않았으면 거짓. */
    boolean lift(UUID userId);

    /** 지금 걸려 있는 정지(풀리는 때가 지났어도 운영자가 풀기 전까지). */
    Optional<AdminUserSuspension> of(UUID userId);
}
