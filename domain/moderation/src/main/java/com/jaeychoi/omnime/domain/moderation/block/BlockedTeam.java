package com.jaeychoi.omnime.domain.moderation.block;

import java.util.UUID;

/** 차단 확인 창에 싣는 모임 — 내보내기(M1)나 나가기(M2)를 고를 수 있다. */
public record BlockedTeam(UUID teamId, String name) {}
