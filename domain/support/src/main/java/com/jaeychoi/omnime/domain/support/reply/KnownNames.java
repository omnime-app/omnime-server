package com.jaeychoi.omnime.domain.support.reply;

import java.util.Set;
import java.util.UUID;

/**
 * 이 사용자에게 보이는 다른 회원의 닉네임(같은 모임·공유·차단 관계). 사용자 글에 이 이름이 나오면 다른 회원의 정보가 섞인 것으로 본다.
 * 본인 닉네임은 들어 있지 않다.
 */
@FunctionalInterface
public interface KnownNames {

    Set<String> othersVisibleTo(UUID userId);
}
