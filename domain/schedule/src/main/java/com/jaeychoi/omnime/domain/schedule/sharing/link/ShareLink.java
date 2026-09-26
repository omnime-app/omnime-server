package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 일정 초대 링크 하나. 토큰 원문은 여기 없다 — 저장소는 해시와 암호문만 들고, 원문은 소유자에게 다시 보여 줄 때만
 * 풀린다({@link IssuedShareLink}).
 *
 * @param role 이 링크로 들어온 사람의 자리. 편집 가능 또는 보기만
 * @param createdBy 만든 사람 = 소유자
 * @param revokedAt 소유자가 끈 시각. 켜져 있으면 비어 있다
 */
public record ShareLink(
        UUID id,
        UUID scheduleId,
        ScheduleRole role,
        UUID createdBy,
        Instant createdAt,
        Instant expiresAt,
        Instant revokedAt) {

    public ShareLink {
        if (role == ScheduleRole.OWNER) {
            throw new IllegalArgumentException("a link cannot hand out the owner's place");
        }
    }

    public boolean isLiveAt(Instant now) {
        return revokedAt == null && expiresAt.isAfter(now);
    }

    /** @throws ShareLinkGoneException 꺼졌거나 끝났다(410). 꺼진 것을 먼저 본다 — 끈 뒤에 끝나도 "꺼졌다"가 맞는 말이다 */
    public ShareLink requireLive(Instant now) {
        if (revokedAt != null) {
            throw new ShareLinkGoneException(id, ShareLinkGoneException.Reason.REVOKED);
        }
        if (!expiresAt.isAfter(now)) {
            throw new ShareLinkGoneException(id, ShareLinkGoneException.Reason.EXPIRED);
        }
        return this;
    }
}
