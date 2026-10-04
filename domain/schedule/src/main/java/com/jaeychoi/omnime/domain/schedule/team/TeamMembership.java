package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Instant;
import java.util.UUID;

/** 모임의 팀원 한 사람(팀장 포함). */
public record TeamMembership(UUID userId, TeamMemberRole role, Instant joinedAt) {}
