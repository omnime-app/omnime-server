package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;

/**
 * 공유 화면의 사람 한 줄.
 *
 * @param nickname 닉네임 그대로(무작위 기본값이어도). 익명화된 사람이면 비어 있다
 * @param joinedAt 소유자는 비어 있다
 * @param joinedViaLabel 들어온 링크의 이름("하객 단톡으로 들어옴"). 소유자에게만 보인다 — 이름은 소유자가 적은 메모다. 그 링크가
 *     이름이 없거나 이미 지워졌으면 비어 있다
 */
public record SharedMember(UUID userId, String nickname, ScheduleRole role, Instant joinedAt, String joinedViaLabel) {

    public SharedMember(UUID userId, String nickname, ScheduleRole role, Instant joinedAt) {
        this(userId, nickname, role, joinedAt, null);
    }
}
