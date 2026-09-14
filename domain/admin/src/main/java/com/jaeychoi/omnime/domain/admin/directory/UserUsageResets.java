package com.jaeychoi.omnime.domain.admin.directory;

import java.time.Instant;
import java.util.UUID;

/**
 * 사용량 초기화를 실제로 남기는 자리. 한도는 {@code domain:interpretation}의 것이고 {@code domain:admin}은
 * 그것을 알지 못하므로, 엮는 일은 {@code app:api}가 한다.
 */
@FunctionalInterface
public interface UserUsageResets {

    /** 회원이 없거나 탈퇴했으면 아무것도 쓰지 않고 {@code false}다. */
    boolean reset(UUID userId, UUID adminId, Instant resetAt);
}
