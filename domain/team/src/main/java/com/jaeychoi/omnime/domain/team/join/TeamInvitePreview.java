package com.jaeychoi.omnime.domain.team.join;

import java.time.Instant;
import java.util.UUID;

import com.jaeychoi.omnime.domain.team.JoinPolicy;

/**
 * 초대를 연 사람이 보는 모임 미리보기. 막힌 경우에도 모임 정보를 함께 준다 — 화면이 그대로 보여 준다.
 *
 * @param ownerId 모임장. 이름은 {@code app:api}가 붙인다
 * @param maxMembers 이 모임의 멤버 자리 수(모임장 포함). <b>모임장의</b> 요금제로 잰다 — {@code TEAM_FULL}과 같은 수다
 * @param upcomingCount 멤버 모두에게 보낸 앞으로 일정 수. 수만 싣는다 — 일정 내용은 멤버가 되어야 본다
 * @param blockedReason 들어갈 수 없는 까닭. 들어갈 수 있거나 이미 멤버·신청 중이면 비어 있다
 */
public record TeamInvitePreview(
        UUID teamId,
        String name,
        String description,
        UUID imageAssetId,
        UUID ownerId,
        int memberCount,
        int maxMembers,
        Instant endsAt,
        int upcomingCount,
        JoinPolicy joinPolicy,
        MyTeamState myState,
        JoinBlockedReason blockedReason) {}
