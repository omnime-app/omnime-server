package com.jaeychoi.omnime.domain.team.join;

import java.util.UUID;

/**
 * 들어가기의 결과.
 *
 * @param requestId 신청을 남겼거나 이미 신청 중이면 그 신청. 아니면 비어 있다
 */
public record JoinedTeam(UUID teamId, JoinOutcome outcome, UUID requestId) {}
