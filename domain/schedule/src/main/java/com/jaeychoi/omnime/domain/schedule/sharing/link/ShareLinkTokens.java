package com.jaeychoi.omnime.domain.schedule.sharing.link;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * 링크 토큰. {@link SecureRandom} 32바이트를 base64url(패딩 없이 43자)로 적는다 — 캘린더 동기화 비밀값과 같은 방식이다.
 * 일정 id나 시각에서 만들지 않는다. 만들면 그 재료를 아는 쪽이 남의 링크를 지어낼 수 있다.
 *
 * <p>저장소는 원문 대신 SHA-256 해시로 찾는다. DB가 새어도 해시로는 링크를 만들 수 없다. 토큰이 이미 충분히 무작위라
 * 소금이나 느린 해시는 필요 없다.
 */
public final class ShareLinkTokens {

    private static final int RANDOM_BYTES = 32;
    private static final SecureRandom RANDOM = new SecureRandom();

    private ShareLinkTokens() {}

    public static String generate() {
        byte[] bytes = new byte[RANDOM_BYTES];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public static byte[] hash(String token) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException("SHA-256 is required by every JVM", impossible);
        }
    }
}
