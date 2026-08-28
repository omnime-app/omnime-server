package com.jaeychoi.omnime.domain.user;

import java.util.UUID;

/**
 * 사용자와 소셜 제공자 계정의 연결. {@code (provider, subject)}가 유일하다.
 *
 * <p>이메일은 보관만 한다. 계정 병합의 근거로 쓰지 않고(Apple은 프라이빗 릴레이 주소를 준다)
 * API 응답에도 넣지 않는다.
 */
public record SocialIdentity(UUID id, UUID userId, SocialProvider provider, String subject, String email) {

    public static SocialIdentity of(UUID userId, VerifiedIdentity identity) {
        return new SocialIdentity(UUID.randomUUID(), userId, identity.provider(), identity.subject(), identity.email());
    }
}
