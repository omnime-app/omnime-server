package com.jaeychoi.omnime.infrastructure.appstore;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Date;
import java.util.List;
import java.util.Map;

import org.bouncycastle.asn1.ASN1ObjectIdentifier;
import org.bouncycastle.asn1.DERNull;
import org.bouncycastle.asn1.x500.X500Name;
import org.bouncycastle.asn1.x509.BasicConstraints;
import org.bouncycastle.asn1.x509.Extension;
import org.bouncycastle.cert.X509CertificateHolder;
import org.bouncycastle.cert.jcajce.JcaX509v3CertificateBuilder;
import org.bouncycastle.operator.jcajce.JcaContentSignerBuilder;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;

/**
 * Apple 모양을 흉내 낸 인증서 사슬(뿌리 → 중간 → 잎)과 그것으로 서명한 거래. 진짜 Apple 뿌리는 우리가 가진
 * 개인 키가 없으므로, 검증기가 믿는 뿌리를 이 가짜로 바꿔 "사슬을 제대로 따라가는가"를 시험한다.
 *
 * <p>Apple의 중간·잎 인증서에는 각자 표식(확장 OID)이 붙어 있고 라이브러리가 그것을 확인한다. 그래서
 * 여기서도 붙인다.
 */
final class FakeAppleChain {

    private static final ASN1ObjectIdentifier INTERMEDIATE_MARKER =
            new ASN1ObjectIdentifier("1.2.840.113635.100.6.2.1");
    private static final ASN1ObjectIdentifier LEAF_MARKER = new ASN1ObjectIdentifier("1.2.840.113635.100.6.11.1");

    private final KeyPair rootKey = ecKey();
    private final KeyPair intermediateKey = ecKey();
    private final KeyPair leafKey = ecKey();
    private final byte[] root;
    private final byte[] intermediate;
    private final byte[] leaf;

    FakeAppleChain() {
        try {
            root = certificate("Fake Apple Root", rootKey, "Fake Apple Root", rootKey, true, null);
            intermediate = certificate(
                    "Fake Apple WWDR", intermediateKey, "Fake Apple Root", rootKey, true, INTERMEDIATE_MARKER);
            leaf = certificate("Fake App Store", leafKey, "Fake Apple WWDR", intermediateKey, false, LEAF_MARKER);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    InputStream rootCertificate() {
        return new ByteArrayInputStream(root);
    }

    /** 이 사슬의 잎 키로 서명한 거래. */
    String sign(Map<String, Object> payload) {
        return sign(payload, leafKey);
    }

    /** 사슬은 그대로 두고 다른 키로 서명한 것. 서명이 인증서와 맞지 않는다. */
    String signWithAnotherKey(Map<String, Object> payload) {
        return sign(payload, ecKey());
    }

    private String sign(Map<String, Object> payload, KeyPair key) {
        Base64.Encoder base64 = Base64.getEncoder();
        return JWT.create()
                .withHeader(Map.of(
                        "x5c",
                        List.of(
                                base64.encodeToString(leaf),
                                base64.encodeToString(intermediate),
                                base64.encodeToString(root))))
                .withPayload(payload)
                .sign(Algorithm.ECDSA256((ECPublicKey) key.getPublic(), (ECPrivateKey) key.getPrivate()));
    }

    private static byte[] certificate(
            String subject,
            KeyPair subjectKey,
            String issuer,
            KeyPair issuerKey,
            boolean ca,
            ASN1ObjectIdentifier marker)
            throws Exception {
        Instant now = Instant.parse("2026-01-01T00:00:00Z");
        JcaX509v3CertificateBuilder builder = new JcaX509v3CertificateBuilder(
                new X500Name("CN=" + issuer),
                BigInteger.valueOf(System.nanoTime()),
                Date.from(now),
                Date.from(now.plus(Duration.ofDays(3650))),
                new X500Name("CN=" + subject),
                subjectKey.getPublic());
        builder.addExtension(Extension.basicConstraints, true, new BasicConstraints(ca));
        if (marker != null) {
            builder.addExtension(marker, false, DERNull.INSTANCE);
        }
        X509CertificateHolder holder =
                builder.build(new JcaContentSignerBuilder("SHA256withECDSA").build(issuerKey.getPrivate()));
        return holder.getEncoded();
    }

    private static KeyPair ecKey() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}
