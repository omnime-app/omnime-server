package com.jaeychoi.omnime.infrastructure.redis;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;

/**
 * 좌표를 그대로 적지 않는 Redis 키. 접두사 뒤에 좌표 조각들의 SHA-256을 붙인다.
 *
 * <p>방 id·메시지 id·연동 id는 본문이 아니어도 누가 어느 방에서 언제 무엇을 했는지 이어 붙일 실마리다. 해시로
 * 두면 같은 좌표인지만 견줄 수 있다. 조각 사이는 NUL로 가른다 — 제공자 id에 나오지 않는 글자라
 * {@code "a:b"+"c"}와 {@code "a"+"b:c"}가 같은 키가 되지 않는다.
 */
record HashedRedisKey(String prefix, List<String> parts) {

    String value() {
        return prefix + HexFormat.of().formatHex(sha256(String.join("\0", parts)));
    }

    private static byte[] sha256(String value) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException missing) {
            throw new IllegalStateException("SHA-256 is required to key redis entries", missing);
        }
    }
}
