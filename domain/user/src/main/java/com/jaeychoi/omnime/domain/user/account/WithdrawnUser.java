package com.jaeychoi.omnime.domain.user.account;

import java.time.Duration;
import java.time.Instant;

/** 탈퇴 표시가 남은 계정. 유예 기간 안이면 같은 소셜 계정으로 되살릴 수 있다. */
public record WithdrawnUser(User user, Instant withdrawnAt) {

    public Instant restorableUntil(Duration gracePeriod) {
        return withdrawnAt.plus(gracePeriod);
    }

    public boolean isRestorable(Instant now, Duration gracePeriod) {
        return now.isBefore(restorableUntil(gracePeriod));
    }
}
