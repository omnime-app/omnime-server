package com.jaeychoi.omnime.infrastructure.ops;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.KeyFactory;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.X509EncodedKeySpec;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HexFormat;

import com.jaeychoi.omnime.domain.support.ops.OpsSignatureException;

/**
 * 운영 채널 요청의 서명 확인. 채널은 {@code 시각 + 본문 원문} 위에 Ed25519로 서명해 보낸다. 본문은 파싱하기 전 바이트 그대로 쓴다 — 다시
 * 직렬화하면 서명이 어긋난다. 오래된 시각도 받지 않는다(같은 요청을 나중에 다시 보내는 것을 막는다).
 */
final class Ed25519Signatures {

    /** Ed25519 공개 키 32바이트 앞에 붙는 X.509 머리(OID 1.3.101.112). JDK는 이 모양으로만 키를 읽는다. */
    private static final byte[] X509_PREFIX = HexFormat.of().parseHex("302a300506032b6570032100");

    static final Duration MAX_AGE = Duration.ofMinutes(5);

    private final PublicKey key;
    private final Clock clock;

    Ed25519Signatures(String publicKeyHex, Clock clock) {
        this.clock = clock;
        try {
            byte[] raw = HexFormat.of().parseHex(publicKeyHex.strip());
            if (raw.length != 32) {
                throw new IllegalArgumentException("an Ed25519 public key is 32 bytes");
            }
            byte[] encoded = new byte[X509_PREFIX.length + raw.length];
            System.arraycopy(X509_PREFIX, 0, encoded, 0, X509_PREFIX.length);
            System.arraycopy(raw, 0, encoded, X509_PREFIX.length, raw.length);
            this.key = KeyFactory.getInstance("Ed25519").generatePublic(new X509EncodedKeySpec(encoded));
        } catch (GeneralSecurityException failure) {
            throw new IllegalStateException("could not read the ops public key", failure);
        }
    }

    void verify(String signatureHex, String timestamp, byte[] body) {
        if (signatureHex == null || timestamp == null || body == null) {
            throw new OpsSignatureException("ops request is missing its signature");
        }
        long seconds;
        try {
            seconds = Long.parseLong(timestamp.strip());
        } catch (NumberFormatException malformed) {
            throw new OpsSignatureException("ops request has a malformed timestamp");
        }
        Duration age = Duration.between(Instant.ofEpochSecond(seconds), clock.instant())
                .abs();
        if (age.compareTo(MAX_AGE) > 0) {
            throw new OpsSignatureException("ops request is too old");
        }
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initVerify(key);
            signature.update(timestamp.strip().getBytes(StandardCharsets.UTF_8));
            signature.update(body);
            if (!signature.verify(HexFormat.of().parseHex(signatureHex.strip()))) {
                throw new OpsSignatureException("ops request signature did not verify");
            }
        } catch (GeneralSecurityException | IllegalArgumentException failure) {
            throw new OpsSignatureException("ops request signature did not verify");
        }
    }
}
