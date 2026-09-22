package com.jaeychoi.omnime.support.common.crypto;

import java.util.Arrays;
import java.util.Base64;

import javax.crypto.spec.SecretKeySpec;

/**
 * 번호가 붙은 열쇠 하나.
 *
 * <p><b>번호가 있어야 열쇠를 갈 수 있다.</b> 번호 없이 잠그면 나중에 어느 행이 옛 열쇠로 잠겼는지 알
 * 방법이 없어, 전부 한 번에 갈아야 하고 도중에 죽으면 반반이 된 채 구분이 안 된다. 지금 연동 토큰
 * 암호화가 그 상태다.
 *
 * @param version 1..255. 봉투 한 바이트에 들어간다
 */
public record DataKey(int version, SecretKeySpec key) {

    /** AES-256. 128비트로 내려 쓸 자리가 아니다 — 여기 담기는 것은 사람의 일정 전체다. */
    public static final int KEY_LENGTH = 32;

    public static final int MIN_VERSION = 1;
    public static final int MAX_VERSION = 255;

    public DataKey {
        if (version < MIN_VERSION || version > MAX_VERSION) {
            throw new IllegalArgumentException("key version must be " + MIN_VERSION + ".." + MAX_VERSION);
        }
        if (key == null) {
            throw new IllegalArgumentException("key is required");
        }
    }

    /**
     * Base64로 적어 둔 열쇠를 읽는다. 설정에서 오는 모양이 이것이다.
     *
     * <p><b>길이가 틀리면 여기서 죽는다.</b> 짧은 열쇠로 조용히 도는 것보다 못 뜨는 편이 낫다 —
     * 뜨고 나면 그 열쇠로 잠근 데이터가 쌓이고, 그때는 되돌리는 값이 훨씬 비싸다.
     * 기존 {@code AesGcmSecretCipher}가 같은 판단을 해 두었다.
     */
    public static DataKey fromBase64(int version, String base64) {
        if (base64 == null || base64.isBlank()) {
            throw new IllegalArgumentException("data key v" + version + " is missing");
        }
        byte[] raw;
        try {
            raw = Base64.getDecoder().decode(base64.strip());
        } catch (IllegalArgumentException notBase64) {
            throw new IllegalArgumentException("data key v" + version + " is not valid Base64", notBase64);
        }
        try {
            if (raw.length != KEY_LENGTH) {
                throw new IllegalArgumentException(
                        "data key v" + version + " must be " + KEY_LENGTH + " bytes, was " + raw.length);
            }
            return new DataKey(version, new SecretKeySpec(raw, "AES"));
        } finally {
            // 복사본은 SecretKeySpec이 들고 있다. 읽어 온 배열은 지우고 나간다 — 힙 덤프에 남을 이유가 없다.
            Arrays.fill(raw, (byte) 0);
        }
    }
}
