package com.jaeychoi.omnime.domain.team.invite;

import java.nio.charset.StandardCharsets;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * 초대 코드를 찾는 열쇠 — 서버 비밀키로 만든 HMAC-SHA256. 코드는 10억 가지뿐이라 SHA-256만으로는 DB가 새면 전부 거꾸로 풀린다.
 * 비밀키는 DB 밖(환경변수)에 있고 {@code app:api}가 이 값을 만들어 넘긴다.
 *
 * <p>순수 계산이라 포트가 아니라 값이다 — 바깥과 아무것도 주고받지 않는다.
 */
public final class InviteCodeDigest {

    private static final String ALGORITHM = "HmacSHA256";

    /** HMAC-SHA256 열쇠는 출력 길이(32바이트)보다 짧으면 안전 여유가 줄어든다. */
    public static final int MIN_SECRET_LENGTH = 32;

    private final SecretKeySpec key;

    public InviteCodeDigest(byte[] secret) {
        if (secret == null || secret.length < MIN_SECRET_LENGTH) {
            throw new IllegalArgumentException(
                    "the invite code secret must be at least " + MIN_SECRET_LENGTH + " bytes");
        }
        this.key = new SecretKeySpec(secret.clone(), ALGORITHM);
    }

    public byte[] of(InviteCode code) {
        try {
            Mac mac = Mac.getInstance(ALGORITHM);
            mac.init(key);
            return mac.doFinal(code.value().getBytes(StandardCharsets.US_ASCII));
        } catch (NoSuchAlgorithmException | InvalidKeyException impossible) {
            throw new IllegalStateException("HmacSHA256 is required by every JVM", impossible);
        }
    }

    @Override
    public String toString() {
        return "InviteCodeDigest(…)";
    }
}
