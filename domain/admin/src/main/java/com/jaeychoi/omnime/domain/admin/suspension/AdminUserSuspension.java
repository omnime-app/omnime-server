package com.jaeychoi.omnime.domain.admin.suspension;

import java.time.Instant;

/**
 * 운영 콘솔이 보는 정지.
 *
 * @param suspendedUntil 비어 있으면 풀 때까지
 * @param active 지금 막고 있는가 — 풀리는 때가 지났으면 거짓이다
 */
public record AdminUserSuspension(Instant suspendedAt, Instant suspendedUntil, String reason, boolean active) {}
