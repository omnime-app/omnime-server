package com.jaeychoi.omnime.domain.moderation.block;

import java.time.Instant;
import java.util.UUID;

/** {@code blockerId}가 {@code blockedId}를 차단했다. 효과는 양쪽에 같이 걸린다(P1). */
public record UserBlock(UUID blockerId, UUID blockedId, Instant blockedAt) {}
