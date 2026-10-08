package com.jaeychoi.omnime.domain.user.suspension;

import java.time.Instant;

/**
 * 운영자가 건 정지. 정지된 사람의 요청은 모두 막히고(403 {@code ACCOUNT_SUSPENDED}) 푸시도 가지 않는다. 쓴 글·일정은 그대로다.
 *
 * @param suspendedUntil 풀리는 때. 비어 있으면 운영자가 풀 때까지다
 * @param reason 운영자가 적은 까닭. 사용자에게 보이지 않는다
 */
public record UserSuspension(Instant suspendedAt, Instant suspendedUntil, String reason) {

    /** {@code now}에 정지 중인가 — 풀리는 때가 지났으면 아니다. */
    public boolean activeAt(Instant now) {
        return suspendedUntil == null || now.isBefore(suspendedUntil);
    }
}
