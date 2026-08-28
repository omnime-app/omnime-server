package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

/**
 * 사용자와 소셜 제공자 계정의 연결. {@code (provider, subject)}가 유일하다.
 *
 * <p>이메일을 담지 않는다. 계정 병합의 근거로 쓰지 않기로 했고, 쓰지 않는 개인정보를 저장하지 않는다.
 */
public record SocialIdentity(UUID id, UUID userId, SocialProvider provider, String subject) {

    public static SocialIdentity of(UUID userId, VerifiedIdentity identity) {
        return new SocialIdentity(UUID.randomUUID(), userId, identity.provider(), identity.subject());
    }
}
