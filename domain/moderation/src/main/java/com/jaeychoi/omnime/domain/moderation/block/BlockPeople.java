package com.jaeychoi.omnime.domain.moderation.block;

import java.util.UUID;

/** 차단할 사람이 있는가 — 없거나 탈퇴한 사람은 차단할 수 없다. 사용자 모듈의 것이라 {@code app:api}가 채운다. */
@FunctionalInterface
public interface BlockPeople {

    boolean exists(UUID userId);
}
