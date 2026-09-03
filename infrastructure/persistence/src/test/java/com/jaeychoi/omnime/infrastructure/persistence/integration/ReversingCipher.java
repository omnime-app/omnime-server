package com.jaeychoi.omnime.infrastructure.persistence.integration;

import java.nio.charset.StandardCharsets;

import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;

/**
 * 뒤집기만 하는 대역. 암호 알고리즘 자체는 {@code AesGcmSecretCipherTest}가 보고, 이 패키지의 경계
 * 테스트가 확인하는 것은 저장소가 평문을 그대로 두지 않고 읽을 때 되돌리는지다 — 그 확인에는 되돌릴 수
 * 있으면서 저장된 값이 눈으로 달라 보이는 변환이면 충분하다.
 */
final class ReversingCipher implements SecretCipher {

    @Override
    public EncryptedSecret encrypt(String plaintext) {
        return new EncryptedSecret(
                new byte[] {1, 2, 3},
                new StringBuilder(plaintext).reverse().toString().getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String decrypt(EncryptedSecret secret) {
        return new StringBuilder(new String(secret.ciphertext(), StandardCharsets.UTF_8))
                .reverse()
                .toString();
    }
}
