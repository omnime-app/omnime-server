package com.jaeychoi.omnime.domain.team.join;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.JoinPolicy;

/**
 * 초대를 연 사람이 보는 모임 미리보기. 막힌 경우에도 모임 정보를 함께 준다 — 화면이 그대로 보여 준다.
 *
 * @param ownerId 모임장. 이름은 {@code app:api}가 붙인다
 * @param blockedReason 들어갈 수 없는 까닭. 들어갈 수 있거나 이미 멤버·신청 중이면 비어 있다
 */
public record TeamInvitePreview(
        UUID teamId,
        String name,
        String description,
        UUID imageAssetId,
        UUID ownerId,
        int memberCount,
        Instant endsAt,
        JoinPolicy joinPolicy,
        MyTeamState myState,
        JoinBlockedReason blockedReason) {}
