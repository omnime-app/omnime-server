package com.jaeychoi.omnime.app.api.e2e;

import java.nio.charset.StandardCharsets;

import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;

/**
 * 암호화하지 않고 그대로 넣었다 그대로 꺼내는 대역.
 *
 * <p>운영 구현({@code AesGcmSecretCipher})은 <b>연동 제공자가 하나라도 켜져 있을 때만</b> 키를 읽고,
 * 그러지 않으면 쓰려는 순간 예외를 던진다. 이 프로파일은 제공자를 전부 꺼 두므로 —— 시험이 밖으로
 * 나가지 않게 하려는 것이 그 목적이다 —— 연동 행을 저장소 포트로 심으려면 이 자리가 필요하다.
 *
 * <p>이 시험이 묻는 것은 탈퇴가 무엇을 놓는가이지 무엇으로 암호화하는가가 아니다. 알고리즘은
 * {@code infrastructure:integration}의 시험이 따로 본다.
 */
final class PassthroughSecretCipher implements SecretCipher {

    private static final byte[] NO_IV = new byte[12];

    @Override
    public EncryptedSecret encrypt(String plaintext) {
        return new EncryptedSecret(NO_IV, plaintext.getBytes(StandardCharsets.UTF_8));
    }

    @Override
    public String decrypt(EncryptedSecret secret) {
        return new String(secret.ciphertext(), StandardCharsets.UTF_8);
    }
}
