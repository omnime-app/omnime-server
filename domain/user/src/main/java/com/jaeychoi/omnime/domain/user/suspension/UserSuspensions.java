package com.jaeychoi.omnime.domain.user.suspension;

import java.util.Optional;
import java.util.UUID;

/** 사용자의 정지 기록({@code users.suspended_*}). 거는 일과 푸는 일은 운영 콘솔의 것이라 여기는 읽기만 한다. */
public interface UserSuspensions {

    /** 걸려 있는 정지. 풀리는 때가 지났어도 운영자가 풀기 전까지는 돌려준다 — 판정은 {@link UserSuspension#activeAt}이 한다. */
    Optional<UserSuspension> of(UUID userId);
}
