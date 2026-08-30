package com.jaeychoi.omnime.infrastructure.push;

import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.NoSuchAlgorithmException;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

/**
 * Apple이 주는 {@code .p8}는 P-256 곡선의 PKCS#8 EC 개인키다. 테스트는 같은 모양의 키를 직접 만들어
 * 쓴다 — 진짜 키는 유료 개발자 프로그램에서만 나오고, 나온다 해도 저장소에 둘 수 없다.
 */
final class EcKeyPairFixture {

    static KeyPair generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
            generator.initialize(new ECGenParameterSpec("secp256r1"));
            return generator.generateKeyPair();
        } catch (NoSuchAlgorithmException | java.security.InvalidAlgorithmParameterException e) {
            throw new IllegalStateException("Could not generate an EC key pair", e);
        }
    }

    /** {@code .p8} 파일에 들어 있는 그대로의 PEM. 어댑터가 헤더/줄바꿈을 벗겨 내는지도 이걸로 확인된다. */
    static String toPem(KeyPair keyPair) {
        String base64 = Base64.getMimeEncoder(64, new byte[] {'\n'})
                .encodeToString(keyPair.getPrivate().getEncoded());
        return "-----BEGIN PRIVATE KEY-----\n" + base64 + "\n-----END PRIVATE KEY-----\n";
    }

    private EcKeyPairFixture() {}
}
