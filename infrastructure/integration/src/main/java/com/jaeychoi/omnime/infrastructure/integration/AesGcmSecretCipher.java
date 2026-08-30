package com.jaeychoi.omnime.infrastructure.integration;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.Base64;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;
import com.jaeychoi.omnime.domain.integration.connection.SecretCipher;

/**
 * AES-256-GCM. IV는 암호문마다 새로 뽑아 함께 저장한다 — GCM에서 같은 키로 IV를 재사용하면 기밀성뿐
 * 아니라 인증까지 무너진다. GCM을 고른 이유는 인증 태그가 함께 붙어 DB에서 암호문을 바꿔치기하면
 * 복호화가 실패하기 때문이다.
 *
 * <p>키가 없거나 길이가 맞지 않으면 <b>기동에서 실패한다.</b> 평문으로 조용히 물러나는 것이 여기서
 * 나올 수 있는 가장 나쁜 결과다.
 */
final class AesGcmSecretCipher implements SecretCipher {

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int KEY_BYTES = 32;
    private static final int IV_BYTES = 12;
    private static final int TAG_BITS = 128;

    private final SecretKey key;
    private final SecureRandom random;

    AesGcmSecretCipher(String base64Key, boolean required, SecureRandom random) {
        this.key = required ? readKey(base64Key) : null;
        this.random = random;
    }

    @Override
    public EncryptedSecret encrypt(String plaintext) {
        byte[] iv = new byte[IV_BYTES];
        random.nextBytes(iv);
        return new EncryptedSecret(iv, apply(Cipher.ENCRYPT_MODE, iv, plaintext.getBytes(StandardCharsets.UTF_8)));
    }

    @Override
    public String decrypt(EncryptedSecret secret) {
        return new String(apply(Cipher.DECRYPT_MODE, secret.iv(), secret.ciphertext()), StandardCharsets.UTF_8);
    }

    private byte[] apply(int mode, byte[] iv, byte[] input) {
        if (key == null) {
            throw new IllegalStateException(
                    "integration.encryption-key is not configured; no integration provider should be enabled");
        }
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(mode, key, new GCMParameterSpec(TAG_BITS, iv));
            return cipher.doFinal(input);
        } catch (GeneralSecurityException e) {
            // 평문이나 암호문은 남기지 않는다. 실패했다는 사실만 올린다.
            throw new IllegalStateException(
                    "Failed to " + (mode == Cipher.ENCRYPT_MODE ? "encrypt" : "decrypt") + " an integration secret", e);
        }
    }

    private static SecretKey readKey(String base64Key) {
        if (base64Key == null || base64Key.isBlank()) {
            throw new IllegalStateException("integration.encryption-key is required when an integration provider "
                    + "is enabled. Set INTEGRATION_ENCRYPTION_KEY to " + KEY_BYTES + " Base64-encoded random bytes.");
        }

        byte[] decoded = decode(base64Key.trim());
        if (decoded.length != KEY_BYTES) {
            throw new IllegalStateException("integration.encryption-key must decode to exactly " + KEY_BYTES
                    + " bytes for AES-256, but it decoded to " + decoded.length);
        }
        return new SecretKeySpec(decoded, "AES");
    }

    private static byte[] decode(String base64Key) {
        try {
            return Base64.getDecoder().decode(base64Key);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("integration.encryption-key is not valid Base64", e);
        }
    }
}
