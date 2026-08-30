package com.jaeychoi.omnime.domain.user.auth.model;

import java.util.UUID;

/**
 * 사용자와 소셜 제공자 계정의 연결. {@code (provider, subject)}가 유일하다.
 *
 * <p>이메일은 계정 병합의 근거로 쓰지 않는다(Apple은 프라이빗 릴레이 주소를 준다). 프로필 화면에
 * 연결된 계정을 보여주는 용도로만 읽는다.
 */
public record SocialIdentity(UUID id, UUID userId, SocialProvider provider, String subject, String email) {

    public static SocialIdentity of(UUID userId, VerifiedIdentity identity) {
        return new SocialIdentity(UUID.randomUUID(), userId, identity.provider(), identity.subject(), identity.email());
    }
}
