package com.jaeychoi.omnime.domain.user.auth.model;

import java.time.Instant;
import java.util.UUID;

/** 불투명 문자열이다. 서명을 검증하는 게 아니라 저장소 조회로 유효성을 확인한다. */
public record RefreshToken(String value, UUID familyId, Instant expiresAt) {}
