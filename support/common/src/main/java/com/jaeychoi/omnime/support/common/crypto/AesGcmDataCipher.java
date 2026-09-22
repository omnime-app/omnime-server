package com.jaeychoi.omnime.support.common.crypto;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.SecureRandom;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import javax.crypto.AEADBadTagException;
import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;

/**
 * AES-256-GCM으로 잠그고, <b>열쇠 번호를 암호문 안에 적어 둔다.</b>
 *
 * <pre>
 * ┌──────┬─────────┬──────────┬──────────────────────┐
 * │ 0x01 │ version │    iv    │ ciphertext ‖ GCM tag │
 * │  1B  │   1B    │   12B    │        가변          │
 * └──────┴─────────┴──────────┴──────────────────────┘
 * </pre>
 *
 * <p><b>번호를 칸이 아니라 봉투에 넣는 이유</b>는 둘이다. 값 하나에 칸이 둘씩 늘지 않는다 — 일정만 해도
 * 제목·설명·장소 셋이라 여섯 칸이 된다. 그리고 <b>번호가 값에 붙어 다녀야</b> 그 값을 다른 표로 옮기거나
 * 캐시에 넣어도 따라간다.
 *
 * <p>첫 바이트는 <b>봉투 판</b>이다. 언젠가 모양을 바꿔야 할 때의 탈출구이고, 지금은 평문이 섞여 들어온
 * 것을 알아보는 데도 쓴다 — 평문 UTF-8이 우연히 {@code 0x01}로 시작할 일은 사실상 없다.
 *
 * <p><b>IV는 암호문마다 새로 뽑는다.</b> 같은 열쇠로 IV를 두 번 쓰면 GCM의 보증이 무너진다. 그 대가로
 * 같은 글도 매번 다른 암호문이 되어 <b>SQL에서 찾거나 정렬할 수 없다</b> — 대신 암호문만 보고 같은 글인지
 * 알 수 없다. 반대로 하면(고정 IV·결정적 암호화) 같음 비교는 열리지만 "회의"·"점심"처럼 되풀이되는
 * 제목이 빈도만으로 드러난다.
 *
 * <p>스레드 사이에서 함께 쓸 수 있다. {@link Cipher}는 부를 때마다 새로 만들고 — 재사용하려면 잠가야
 * 하는데 만드는 값이 그보다 싸다 — {@link SecureRandom}은 스스로 안전하다.
 */
public final class AesGcmDataCipher implements DataCipher {

    /** 지금 봉투 판. 모양을 바꾸면 올리고, 읽는 쪽은 옛 판도 계속 읽는다. */
    static final byte FORMAT_V1 = 0x01;

    private static final String TRANSFORMATION = "AES/GCM/NoPadding";
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BITS = 128;
    private static final int HEADER_LENGTH = 2;
    private static final int MINIMUM_LENGTH = HEADER_LENGTH + IV_LENGTH + TAG_LENGTH_BITS / 8;

    private final Map<Integer, DataKey> keys;
    private final DataKey current;
    private final SecureRandom random = new SecureRandom();

    /**
     * @param keys 들고 있는 열쇠 전부. <b>읽기는 이 가운데 아무것으로나</b> 한다
     * @param currentVersion 지금 <b>잠글 때</b> 쓸 번호. 하나뿐이다 — 새로 쓰는 것이 두 열쇠로 갈리면
     *     "옛 열쇠가 몇 건 남았나"가 줄어들다 늘어난다
     */
    public AesGcmDataCipher(List<DataKey> keys, int currentVersion) {
        if (keys == null || keys.isEmpty()) {
            throw new IllegalArgumentException("at least one data key is required");
        }
        this.keys = keys.stream().collect(Collectors.toUnmodifiableMap(DataKey::version, Function.identity()));
        this.current = this.keys.get(currentVersion);
        if (this.current == null) {
            throw new IllegalArgumentException("current data key v" + currentVersion + " is not among the keys given");
        }
    }

    @Override
    public byte[] seal(String plainText) {
        if (plainText == null) {
            return null;
        }
        byte[] iv = new byte[IV_LENGTH];
        random.nextBytes(iv);
        byte[] cipherText = run(Cipher.ENCRYPT_MODE, current, iv, plainText.getBytes(StandardCharsets.UTF_8));
        return ByteBuffer.allocate(HEADER_LENGTH + IV_LENGTH + cipherText.length)
                .put(FORMAT_V1)
                .put((byte) current.version())
                .put(iv)
                .put(cipherText)
                .array();
    }

    @Override
    public String open(byte[] sealed) {
        if (sealed == null) {
            return null;
        }
        DataKey key = keys.get(keyVersionOf(sealed));
        if (key == null) {
            throw new DataDecryptionException(DataDecryptionException.Reason.UNKNOWN_KEY);
        }
        byte[] iv = new byte[IV_LENGTH];
        System.arraycopy(sealed, HEADER_LENGTH, iv, 0, IV_LENGTH);
        int bodyOffset = HEADER_LENGTH + IV_LENGTH;
        byte[] body = new byte[sealed.length - bodyOffset];
        System.arraycopy(sealed, bodyOffset, body, 0, body.length);
        return new String(run(Cipher.DECRYPT_MODE, key, iv, body), StandardCharsets.UTF_8);
    }

    @Override
    public int keyVersionOf(byte[] sealed) {
        if (sealed == null) {
            throw new DataDecryptionException(DataDecryptionException.Reason.NOT_AN_ENVELOPE);
        }
        if (sealed.length < MINIMUM_LENGTH) {
            throw new DataDecryptionException(DataDecryptionException.Reason.NOT_AN_ENVELOPE);
        }
        if (sealed[0] != FORMAT_V1) {
            throw new DataDecryptionException(DataDecryptionException.Reason.UNKNOWN_FORMAT);
        }
        return Byte.toUnsignedInt(sealed[1]);
    }

    private static byte[] run(int mode, DataKey key, byte[] iv, byte[] input) {
        try {
            Cipher cipher = Cipher.getInstance(TRANSFORMATION);
            cipher.init(mode, key.key(), new GCMParameterSpec(TAG_LENGTH_BITS, iv));
            return cipher.doFinal(input);
        } catch (AEADBadTagException tampered) {
            throw new DataDecryptionException(DataDecryptionException.Reason.TAMPERED, tampered);
        } catch (GeneralSecurityException impossible) {
            // AES/GCM은 모든 JVM이 갖추도록 규격에 박혀 있고, 길이는 위에서 이미 걸렀다.
            throw new IllegalStateException(TRANSFORMATION + " is required by the platform", impossible);
        }
    }
}
