package com.jaeychoi.omnime.domain.team.invite;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 초대 링크·QR의 토큰. 일정 공유 링크와 같은 방식이다 — {@link SecureRandom} 32바이트를 base64url(패딩 없이 43자)로 적는다.
 * 모임 id나 시각에서 만들지 않는다. 만들면 그 재료를 아는 쪽이 남의 초대를 지어낼 수 있다.
 *
 * <p>저장소는 원문 대신 SHA-256 해시로 찾는다. 토큰이 이미 충분히 무작위라 소금이나 느린 해시는 필요 없다. (공유 링크의 같은
 * 도우미는 {@code domain:schedule} 안에 있어 가져다 쓸 수 없다 — 도메인끼리 의존하지 않는다.)
 */
public record InviteToken(String value) {

    private static final int RANDOM_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    public InviteToken {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("an invite token is required");
        }
    }

    public static InviteToken generate() {
        byte[] bytes = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(bytes);
        return new InviteToken(Base64.getUrlEncoder().withoutPadding().encodeToString(bytes));
    }

    public byte[] hash() {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every JVM", impossible);
        }
    }

    /** <b>토큰을 찍지 않는다.</b> 로그에 남으면 그 자리에서 누구나 모임에 들어올 수 있다. */
    @Override
    public String toString() {
        return "InviteToken(…)";
    }
}
