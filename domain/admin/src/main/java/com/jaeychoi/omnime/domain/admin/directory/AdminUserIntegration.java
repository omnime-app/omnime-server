package com.jaeychoi.omnime.domain.admin.directory;

import java.time.Instant;

/**
 * 회원이 붙여 둔 메신저 연동 하나.
 *
 * <p>{@code needsReconsent}는 저장된 상태가 아니라 <b>지금 시점의 상태</b>다. 리프레시 토큰이
 * 만료됐으면 배치가 돌기 전에도 재동의가 필요하고, 콘솔이 보는 것은 그 사실이어야 한다.
 */
public record AdminUserIntegration(String providerKey, Instant connectedAt, long roomCount, boolean needsReconsent) {}
