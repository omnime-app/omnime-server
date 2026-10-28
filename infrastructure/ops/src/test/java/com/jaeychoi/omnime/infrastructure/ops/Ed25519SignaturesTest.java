package com.jaeychoi.omnime.infrastructure.ops;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.Signature;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.HexFormat;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.support.ops.OpsSignatureException;

/** 서명이 서야만 들어온다 — 바뀐 본문, 다른 키, 오래된 시각, 빠진 머리는 모두 막힌다. */
class Ed25519SignaturesTest {

    private static final Instant NOW = Instant.parse("2026-10-28T09:00:00Z");
    private static final byte[] BODY = "{\"type\":1}".getBytes(StandardCharsets.UTF_8);

    private final KeyPair keys = generate();
    private final Ed25519Signatures signatures =
            new Ed25519Signatures(publicHex(keys), Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void acceptsASignedFreshRequest() {
        String timestamp = Long.toString(NOW.getEpochSecond());

        assertThatCode(() -> signatures.verify(sign(keys, timestamp, BODY), timestamp, BODY))
                .doesNotThrowAnyException();
    }

    @Test
    void refusesATamperedBodyAnotherKeyAStaleTimeAndMissingHeaders() {
        String timestamp = Long.toString(NOW.getEpochSecond());
        String signature = sign(keys, timestamp, BODY);
        String stale = Long.toString(
                NOW.minus(Ed25519Signatures.MAX_AGE).minusSeconds(1).getEpochSecond());

        assertThatThrownBy(
                        () -> signatures.verify(signature, timestamp, "{\"type\":3}".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(OpsSignatureException.class);
        assertThatThrownBy(() -> signatures.verify(sign(generate(), timestamp, BODY), timestamp, BODY))
                .isInstanceOf(OpsSignatureException.class);
        assertThatThrownBy(() -> signatures.verify(sign(keys, stale, BODY), stale, BODY))
                .isInstanceOf(OpsSignatureException.class);
        assertThatThrownBy(() -> signatures.verify(null, timestamp, BODY)).isInstanceOf(OpsSignatureException.class);
        assertThatThrownBy(() -> signatures.verify("zz", timestamp, BODY)).isInstanceOf(OpsSignatureException.class);
    }

    static KeyPair generate() {
        try {
            return KeyPairGenerator.getInstance("Ed25519").generateKeyPair();
        } catch (java.security.GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static String publicHex(KeyPair pair) {
        byte[] encoded = pair.getPublic().getEncoded();
        return HexFormat.of().formatHex(Arrays.copyOfRange(encoded, encoded.length - 32, encoded.length));
    }

    static String sign(KeyPair pair, String timestamp, byte[] body) {
        try {
            Signature signature = Signature.getInstance("Ed25519");
            signature.initSign(pair.getPrivate());
            signature.update(timestamp.getBytes(StandardCharsets.UTF_8));
            signature.update(body);
            return HexFormat.of().formatHex(signature.sign());
        } catch (java.security.GeneralSecurityException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
