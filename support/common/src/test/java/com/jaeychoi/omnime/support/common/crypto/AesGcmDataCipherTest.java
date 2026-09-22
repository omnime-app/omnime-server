package com.jaeychoi.omnime.support.common.crypto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.Base64;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/**
 * 봉투에 열쇠 번호를 적어 두는 것이 이 구현의 요점이다. 번호가 없으면 열쇠를 갈 때 어느 행이 옛
 * 열쇠로 잠겼는지 알 수 없고, 그러면 <b>영영 갈 수 없다.</b>
 */
class AesGcmDataCipherTest {

    private static final DataKey V1 = key(1);
    private static final DataKey V2 = key(2);

    private final DataCipher cipher = new AesGcmDataCipher(List.of(V1), 1);

    @Test
    void sealsAndOpensTheSameText() {
        byte[] sealed = cipher.seal("2월 14일 산부인과 진료");

        assertThat(cipher.open(sealed)).isEqualTo("2월 14일 산부인과 진료");
    }

    /** 잠근 것이 평문을 담고 있으면 잠근 뜻이 없다. */
    @Test
    void theSealedBytesDoNotContainThePlainText() {
        byte[] sealed = cipher.seal("산부인과");

        assertThat(new String(sealed, StandardCharsets.UTF_8)).doesNotContain("산부인과");
    }

    /** 없는 값은 없는 채로 지나간다. 빈 값과 가르는 일은 부르는 쪽이 한다. */
    @Test
    void nullPassesThrough() {
        assertThat(cipher.seal(null)).isNull();
        assertThat(cipher.open(null)).isNull();
    }

    @Test
    void anEmptyStringIsNotNull() {
        assertThat(cipher.open(cipher.seal(""))).isEmpty();
    }

    /**
     * 같은 열쇠로 IV를 두 번 쓰면 GCM의 보증이 무너진다. 그리고 같은 글이 같은 암호문이 되면
     * "회의"·"점심"처럼 되풀이되는 제목이 빈도만으로 드러난다.
     */
    @Test
    void theSameTextSealsDifferentlyEveryTime() {
        Set<String> distinct = IntStream.range(0, 200)
                .mapToObj(i -> Base64.getEncoder().encodeToString(cipher.seal("회의")))
                .collect(Collectors.toSet());

        assertThat(distinct).hasSize(200);
    }

    /** 열쇠를 갈 때 "옛 열쇠로 잠긴 것이 몇 건 남았나"를 세는 자리다. 풀지 않고 읽어야 한다. */
    @Test
    void theKeyVersionIsReadableWithoutOpening() {
        DataCipher onV2 = new AesGcmDataCipher(List.of(V1, V2), 2);

        assertThat(onV2.keyVersionOf(onV2.seal("무엇"))).isEqualTo(2);
    }

    /** 회전 중에는 두 열쇠가 섞여 있다. 읽기는 둘 다 되어야 한다. */
    @Test
    void readsWhatAnOlderKeySealed() {
        byte[] sealedOnV1 = new AesGcmDataCipher(List.of(V1), 1).seal("옛 열쇠로 잠근 것");
        DataCipher afterRotation = new AesGcmDataCipher(List.of(V1, V2), 2);

        assertThat(afterRotation.open(sealedOnV1)).isEqualTo("옛 열쇠로 잠근 것");
        assertThat(afterRotation.keyVersionOf(sealedOnV1)).isEqualTo(1);
    }

    /** 잠그는 것은 언제나 지금 번호 하나다. 갈리면 "몇 건 남았나"가 줄어들다 늘어난다. */
    @Test
    void alwaysSealsWithTheCurrentKey() {
        DataCipher afterRotation = new AesGcmDataCipher(List.of(V1, V2), 2);

        assertThat(afterRotation.keyVersionOf(afterRotation.seal("새로 쓰는 것"))).isEqualTo(2);
    }

    /** <b>설정 문제이지 데이터 문제가 아니다.</b> 옛 열쇠를 너무 일찍 지운 자리가 여기로 온다. */
    @Test
    void refusesWhatItHasNoKeyFor() {
        byte[] sealedOnV2 = new AesGcmDataCipher(List.of(V2), 2).seal("무엇");

        assertThatThrownBy(() -> cipher.open(sealedOnV2))
                .isInstanceOf(DataDecryptionException.class)
                .extracting(e -> ((DataDecryptionException) e).reason())
                .isEqualTo(DataDecryptionException.Reason.UNKNOWN_KEY);
    }

    @Test
    void anUnknownKeyIsAConfigurationProblemAndTamperingIsNot() {
        assertThat(new DataDecryptionException(DataDecryptionException.Reason.UNKNOWN_KEY).isConfigurationProblem())
                .isTrue();
        assertThat(new DataDecryptionException(DataDecryptionException.Reason.TAMPERED).isConfigurationProblem())
                .isFalse();
    }

    /** 평문이 섞여 들어온 것을 알아본다. 옮기는 도중에 반드시 만나는 경우다. */
    @Test
    void plainTextIsNotAnEnvelope() {
        assertThatThrownBy(() -> cipher.open("그냥 적어 둔 글".getBytes(StandardCharsets.UTF_8)))
                .isInstanceOf(DataDecryptionException.class)
                .extracting(e -> ((DataDecryptionException) e).reason())
                .isEqualTo(DataDecryptionException.Reason.NOT_AN_ENVELOPE);
    }

    @Test
    void somethingTooShortToBeAnEnvelope() {
        assertThatThrownBy(() -> cipher.open(new byte[] {0x01, 0x01}))
                .isInstanceOf(DataDecryptionException.class)
                .extracting(e -> ((DataDecryptionException) e).reason())
                .isEqualTo(DataDecryptionException.Reason.NOT_AN_ENVELOPE);
    }

    /** 첫 바이트가 봉투 판이다. 모르는 판을 만나면 "열쇠가 없다"가 아니라 이 말을 해야 한다. */
    @Test
    void anUnknownEnvelopeFormat() {
        byte[] sealed = cipher.seal("무엇");
        sealed[0] = 0x7F;

        assertThatThrownBy(() -> cipher.open(sealed))
                .isInstanceOf(DataDecryptionException.class)
                .extracting(e -> ((DataDecryptionException) e).reason())
                .isEqualTo(DataDecryptionException.Reason.UNKNOWN_FORMAT);
    }

    /** GCM 태그가 하는 일이다. 한 바이트만 바뀌어도 풀리지 않는다. */
    @Test
    void refusesContentThatWasChanged() {
        byte[] sealed = cipher.seal("2월 14일 산부인과 진료");
        sealed[sealed.length - 1] ^= 0x01;

        assertThatThrownBy(() -> cipher.open(sealed))
                .isInstanceOf(DataDecryptionException.class)
                .extracting(e -> ((DataDecryptionException) e).reason())
                .isEqualTo(DataDecryptionException.Reason.TAMPERED);
    }

    /** 예외가 로그로 나간다. 지키려고 잠근 값이 거기 적히면 안 된다. */
    @Test
    void theFailureMessageCarriesNoContent() {
        byte[] sealed = cipher.seal("산부인과");
        sealed[sealed.length - 1] ^= 0x01;

        assertThatThrownBy(() -> cipher.open(sealed))
                .hasMessageNotContaining("산부인과")
                .hasMessage("failed to decrypt: TAMPERED");
    }

    /** 긴 글도 그대로 돌아온다. 설명 칸은 TEXT라 길이가 정해져 있지 않다. */
    @Test
    void handlesLongText() {
        String long1 = "가".repeat(20_000);

        assertThat(cipher.open(cipher.seal(long1))).isEqualTo(long1);
    }

    @Test
    void refusesAKeyOfTheWrongLength() {
        assertThatThrownBy(() -> DataKey.fromBase64(1, Base64.getEncoder().encodeToString(new byte[16])))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("32 bytes");
    }

    @Test
    void refusesAMissingKey() {
        assertThatThrownBy(() -> DataKey.fromBase64(1, "  ")).hasMessageContaining("missing");
    }

    @Test
    void refusesAKeyThatIsNotBase64() {
        assertThatThrownBy(() -> DataKey.fromBase64(1, "이건 Base64가 아니다")).hasMessageContaining("Base64");
    }

    /** 번호는 봉투 한 바이트에 들어간다. 그 밖의 값은 애초에 만들 수 없어야 한다. */
    @Test
    void refusesAVersionThatDoesNotFitTheEnvelope() {
        assertThatThrownBy(() -> new DataKey(0, V1.key())).hasMessageContaining("1..255");
        assertThatThrownBy(() -> new DataKey(256, V1.key())).hasMessageContaining("1..255");
    }

    /** 잠글 열쇠를 못 찾으면 뜨지 않는다. 열쇠 없이 도는 것보다 못 뜨는 편이 낫다. */
    @Test
    void refusesToStartWhenTheCurrentKeyIsMissing() {
        assertThatThrownBy(() -> new AesGcmDataCipher(List.of(V1), 2))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("v2");
    }

    @Test
    void refusesToStartWithNoKeysAtAll() {
        assertThatThrownBy(() -> new AesGcmDataCipher(List.of(), 1)).hasMessageContaining("at least one");
    }

    private static DataKey key(int version) {
        byte[] raw = new byte[DataKey.KEY_LENGTH];
        new SecureRandom().nextBytes(raw);
        return DataKey.fromBase64(version, Base64.getEncoder().encodeToString(raw));
    }
}
