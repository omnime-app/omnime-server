package com.jaeychoi.omnime.domain.team.block;

import java.util.UUID;

/** 차단 확인 창에 싣는 모임 하나. */
public record BlockedPairTeam(UUID teamId, String name) {}
