package com.jaeychoi.omnime.domain.moderation.block;

import java.util.UUID;

import com.jaeychoi.omnime.support.common.DomainException;

/** 차단할 사람이 없거나 탈퇴했다. HTTP 404 {@code USER_NOT_FOUND}. */
public class BlockTargetNotFoundException extends DomainException {

    public BlockTargetNotFoundException(UUID userId) {
        super("User to block not found: " + userId);
    }
}
