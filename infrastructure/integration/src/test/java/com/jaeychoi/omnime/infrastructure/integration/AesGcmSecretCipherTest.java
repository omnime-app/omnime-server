package com.jaeychoi.omnime.infrastructure.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.security.SecureRandom;
import java.util.Base64;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.integration.connection.EncryptedSecret;

class AesGcmSecretCipherTest {

    private static final String KEY = Base64.getEncoder().encodeToString("omnime-test-integration-key-32b!".getBytes());

    private final AesGcmSecretCipher cipher = new AesGcmSecretCipher(KEY, true, new SecureRandom());

    @Test
    void roundTripsASecret() {
        EncryptedSecret encrypted = cipher.encrypt("refresh-token-value");

        assertThat(new String(encrypted.ciphertext())).doesNotContain("refresh-token-value");
        assertThat(cipher.decrypt(encrypted)).isEqualTo("refresh-token-value");
    }

    /** 같은 키로 IV를 재사용하면 GCM의 보증이 무너진다. 암호문마다 새로 뽑는지 확인한다. */
    @Test
    void usesAFreshInitialisationVectorEveryTime() {
        EncryptedSecret first = cipher.encrypt("same-value");
        EncryptedSecret second = cipher.encrypt("same-value");

        assertThat(first.iv()).isNotEqualTo(second.iv());
        assertThat(first.ciphertext()).isNotEqualTo(second.ciphertext());
    }

    /** GCM의 인증 태그 덕분에 DB에서 암호문을 바꿔치기하면 복호화가 실패한다. */
    @Test
    void refusesACiphertextThatWasTamperedWith() {
        EncryptedSecret encrypted = cipher.encrypt("refresh-token-value");
        encrypted.ciphertext()[0] ^= 0x01;

        assertThatThrownBy(() -> cipher.decrypt(encrypted))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("decrypt");
    }

    @Test
    void refusesToStartWithoutAKeyWhenAProviderIsEnabled() {
        assertThatThrownBy(() -> new AesGcmSecretCipher("", true, new SecureRandom()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("INTEGRATION_ENCRYPTION_KEY");
        assertThatThrownBy(() -> new AesGcmSecretCipher(null, true, new SecureRandom()))
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void refusesToStartWithAKeyOfTheWrongLength() {
        String tooShort = Base64.getEncoder().encodeToString("16-byte-key-here".getBytes());

        assertThatThrownBy(() -> new AesGcmSecretCipher(tooShort, true, new SecureRandom()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void refusesToStartWithAKeyThatIsNotBase64() {
        assertThatThrownBy(() -> new AesGcmSecretCipher("not base64!!", true, new SecureRandom()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Base64");
    }

    /** 제공자가 하나도 켜져 있지 않으면 키 없이도 뜬다. 다만 쓰려고 하면 평문으로 물러나지 않고 막는다. */
    @Test
    void startsWithoutAKeyWhenNoProviderIsEnabledButRefusesToEncrypt() {
        AesGcmSecretCipher unconfigured = new AesGcmSecretCipher("", false, new SecureRandom());

        assertThatThrownBy(() -> unconfigured.encrypt("refresh-token-value"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not configured");
    }
}
