package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 일정 초대 링크 하나. 토큰 원문은 여기 없다 — 저장소는 해시와 암호문만 들고, 원문은 소유자에게 다시 보여 줄 때만
 * 풀린다({@link IssuedShareLink}).
 *
 * <p>링크를 여러 개 두는 까닭은 보내는 곳이 다르기 때문이다. 그래서 링크마다 보낸 곳의 이름·인원·가릴 칸·권한을 따로 갖는다.
 *
 * @param role 이 링크로 들어온 사람의 자리. 편집 가능·체크만 가능·보기만
 * @param createdBy 만든 사람 = 소유자
 * @param expiresAt 끝나는 때. 끄기 전까지 켜 두는 링크는 비어 있다
 * @param revokedAt 소유자가 끈 시각. 켜져 있으면 비어 있다
 * @param maxJoins 이 링크로 들어올 수 있는 사람 수. 비어 있으면 일정 한도까지다
 * @param label 보낸 곳의 이름("하객 단톡"). 비어 있을 수 있다
 * @param hidden 이 링크로 들어온 사람에게 가릴 칸. 들어올 때 멤버에게 옮겨 적는다
 */
public record ShareLink(
        UUID id,
        UUID scheduleId,
        ScheduleRole role,
        UUID createdBy,
        Instant createdAt,
        Instant expiresAt,
        Instant revokedAt,
        Integer maxJoins,
        String label,
        HiddenFields hidden) {

    /** 보낸 곳의 이름은 이만큼까지다. 관리 줄·QR 카드 한 줄에 들어가는 길이다. */
    public static final int MAX_LABEL_LENGTH = 30;

    public ShareLink {
        if (role == ScheduleRole.OWNER) {
            throw new IllegalArgumentException("a link cannot hand out the owner's place");
        }
        if (maxJoins != null && maxJoins < 1) {
            throw new IllegalArgumentException("a link must let at least one person in: " + maxJoins);
        }
        hidden = hidden == null ? HiddenFields.none() : hidden;
    }

    /** 이름·인원·가림 없이. */
    public ShareLink(
            UUID id,
            UUID scheduleId,
            ScheduleRole role,
            UUID createdBy,
            Instant createdAt,
            Instant expiresAt,
            Instant revokedAt) {
        this(id, scheduleId, role, createdBy, createdAt, expiresAt, revokedAt, null, null, HiddenFields.none());
    }

    /** 끄기 전까지 켜 두는 링크인가. */
    public boolean untilRevoked() {
        return expiresAt == null;
    }

    public boolean isLiveAt(Instant now) {
        return revokedAt == null && (expiresAt == null || expiresAt.isAfter(now));
    }

    /** @throws ShareLinkGoneException 꺼졌거나 끝났다(410). 꺼진 것을 먼저 본다 — 끈 뒤에 끝나도 "꺼졌다"가 맞는 말이다 */
    public ShareLink requireLive(Instant now) {
        if (revokedAt != null) {
            throw new ShareLinkGoneException(id, ShareLinkGoneException.Reason.REVOKED);
        }
        if (expiresAt != null && !expiresAt.isAfter(now)) {
            throw new ShareLinkGoneException(id, ShareLinkGoneException.Reason.EXPIRED);
        }
        return this;
    }

    /**
     * 보낸 곳의 이름을 다듬는다 — 앞뒤 공백을 떼고, 비었으면 이름 없음이다.
     *
     * @throws InvalidShareLinkException {@value #MAX_LABEL_LENGTH}자를 넘는다(400)
     */
    public static String normalizedLabel(String label) {
        if (label == null || label.isBlank()) {
            return null;
        }
        String stripped = label.strip();
        if (stripped.codePointCount(0, stripped.length()) > MAX_LABEL_LENGTH) {
            throw new InvalidShareLinkException(InvalidShareLinkException.Reason.LABEL_TOO_LONG);
        }
        return stripped;
    }
}
