package com.jaeychoi.omnime.domain.admin.directory;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/**
 * 가리는 일을 서버가 한다. 원문을 내려보내고 화면에서 가리면 네트워크 탭에 원문이 남고, 그러면
 * "누가 무엇을 열어 봤는가"를 적어 둔 감사 로그가 아무것도 증명하지 못한다.
 */
class MaskedEmailTest {

    @Test
    void keepsTwoLettersAndTheDomain() {
        assertThat(MaskedEmail.of("jaeychoi@gmail.com")).isEqualTo("ja****@gmail.com");
    }

    /** 앞 두 글자는 CS가 통화하며 대조할 최소한이다. 그보다 짧으면 남길 것이 없다. */
    @Test
    void leavesNothingWhenTheNameIsTooShort() {
        assertThat(MaskedEmail.of("ab@gmail.com")).isEqualTo("****@gmail.com");
        assertThat(MaskedEmail.of("a@gmail.com")).isEqualTo("****@gmail.com");
    }

    /**
     * <b>별표 개수가 원문 길이를 따라가면 안 된다.</b> 따라가면 가린 값에서 길이가 새어 나가고,
     * 길이는 후보를 좁히는 데 쓸 수 있는 정보다.
     */
    @Test
    void doesNotLeakHowLongTheNameWas() {
        assertThat(MaskedEmail.of("abc@x.com")).isEqualTo(MaskedEmail.of("abcdefghijklmnop@x.com"));
    }

    /** 대소문자를 접는다. 같은 계정이 조회할 때마다 다르게 보이면 대조가 안 된다. */
    @Test
    void foldsCase() {
        assertThat(MaskedEmail.of("JaeyChoi@Gmail.COM")).isEqualTo("ja****@gmail.com");
    }

    /** 애플은 이메일 가리기를 켜면 주지 않는다. 가릴 것이 없으면 없는 채로 둔다. */
    @Test
    void leavesAnAbsentEmailAbsent() {
        assertThat(MaskedEmail.of(null)).isNull();
        assertThat(MaskedEmail.of("   ")).isNull();
    }

    /** 형태를 못 믿는 값에서 일부를 남기면 무엇을 남긴 것인지 알 수 없다. */
    @Test
    void masksEverythingWhenItIsNotAnEmail() {
        assertThat(MaskedEmail.of("not-an-email")).isEqualTo("****");
        assertThat(MaskedEmail.of("@gmail.com")).isEqualTo("****");
    }
}
