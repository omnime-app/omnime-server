package com.jaeychoi.omnime.domain.moderation.block;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** 차단 표({@code user_blocks}). */
public interface UserBlocks {

    /** 넣는다. 이미 있으면 그대로 두고 그때의 줄을 돌려준다. */
    UserBlock add(UserBlock block);

    /** 지운다. 없었으면 거짓. */
    boolean remove(UUID blockerId, UUID blockedId);

    Optional<UserBlock> find(UUID blockerId, UUID blockedId);

    /** 이 사람이 차단한 사람들, 최근에 차단한 차례. */
    List<UserBlock> blockedBy(UUID blockerId);
}
