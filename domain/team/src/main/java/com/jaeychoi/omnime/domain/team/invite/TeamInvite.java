package com.jaeychoi.omnime.domain.team.invite;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * 모임의 초대. <b>모임마다 하나뿐이다</b> — 모임장 말고는 초대할 수 없고 초대마다 다른 권한도 없으니 여럿 둘 까닭이 없다. 토큰·코드
 * 원문은 여기 없다(저장소는 해시와 암호문만 든다).
 *
 * <p>"새 초대 만들기"는 같은 행에서 토큰·코드를 새로 뽑고 회차를 올리고 기간을 다시 {@link #VALIDITY}로 둔다 — 이전 링크·QR·코드는
 * 그 순간 쓸 수 없다. "그 초대로는 못 들어옴"은 이 회차로 가른다.
 *
 * @param generation 새로 만들 때마다 1씩 오른다. 모임을 만들 때 1이다
 * @param issuedBy 만든 사람 = 그때의 모임장
 * @param expiresAt 늘 {@code issuedAt + VALIDITY}
 * @param revokedAt 모임장이 끈 시각. 켜져 있으면 비어 있다
 */
public record TeamInvite(
        UUID teamId, int generation, UUID issuedBy, Instant issuedAt, Instant expiresAt, Instant revokedAt) {

    /** 초대 기간. 고를 수 없다. */
    public static final Duration VALIDITY = Duration.ofDays(7);

    public TeamInvite {
        if (generation < 1) {
            throw new IllegalArgumentException("invite generation starts at 1: " + generation);
        }
    }

    /** 모임을 만들 때 함께 만드는 첫 초대. */
    public static TeamInvite first(UUID teamId, UUID issuedBy, Instant now) {
        return new TeamInvite(teamId, 1, issuedBy, now, now.plus(VALIDITY), null);
    }

    /** 새 초대 — 회차를 올리고 기간을 다시 잡는다. 꺼져 있던 초대도 이것으로 다시 켜진다. */
    public TeamInvite renewed(UUID issuedBy, Instant now) {
        return new TeamInvite(teamId, generation + 1, issuedBy, now, now.plus(VALIDITY), null);
    }

    public boolean isLiveAt(Instant now) {
        return revokedAt == null && expiresAt.isAfter(now);
    }

    /** @throws TeamInviteGoneException 꺼졌거나 기간이 지났다(410). 꺼진 것을 먼저 본다 */
    public TeamInvite requireLive(Instant now) {
        if (revokedAt != null) {
            throw new TeamInviteGoneException(teamId, TeamInviteGoneException.Reason.REVOKED);
        }
        if (!expiresAt.isAfter(now)) {
            throw new TeamInviteGoneException(teamId, TeamInviteGoneException.Reason.EXPIRED);
        }
        return this;
    }
}
