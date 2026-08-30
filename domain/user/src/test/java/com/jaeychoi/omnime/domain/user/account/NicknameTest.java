package com.jaeychoi.omnime.domain.user.account;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.text.Normalizer;

import org.junit.jupiter.api.Test;

class NicknameTest {

    /** 조합형(자모)과 완성형은 눈에 같고 바이트로 다르다. 합쳐 두지 않으면 유일성 검사를 그냥 통과한다. */
    @Test
    void composesDecomposedHangulSoLookalikesAreOneName() {
        String decomposed = Normalizer.normalize("재영", Normalizer.Form.NFD);

        assertThat(decomposed).isNotEqualTo("재영");
        assertThat(Nickname.of(decomposed)).isEqualTo(Nickname.of("재영"));
        assertThat(Nickname.of(decomposed).value()).hasSize(2);
    }

    @Test
    void foldsCaseIntoTheUniquenessKeyButKeepsTheTypedValue() {
        Nickname typed = Nickname.of("JaeYong");

        assertThat(typed.value()).isEqualTo("JaeYong");
        assertThat(typed.key()).isEqualTo(Nickname.of("jaeyong").key());
    }

    @Test
    void trimsSurroundingWhitespaceAndCollapsesInnerRuns() {
        assertThat(Nickname.of("  김   재영\t").value()).isEqualTo("김 재영");
    }

    /** 줄바꿈이나 줄 바꿈 없는 공백(NBSP)도 보통 공백으로 접는다. 보이지 않는 차이로 두 이름이 생기면 안 된다. */
    @Test
    void collapsesWhitespaceThatDoesNotLookLikeASpace() {
        assertThat(Nickname.of("\uAE40\u00A0\uC7AC\uC601")).isEqualTo(Nickname.of("\uAE40 \uC7AC\uC601"));
        assertThat(Nickname.of("\uAE40\n\uC7AC\uC601")).isEqualTo(Nickname.of("\uAE40 \uC7AC\uC601"));
        assertThat(Nickname.of("\u00A0\uC7AC\uC601\u00A0")).isEqualTo(Nickname.of("\uC7AC\uC601"));
    }

    @Test
    void rejectsANameThatIsBlankOnceNormalized() {
        assertThatThrownBy(() -> Nickname.of("   ")).isInstanceOf(InvalidNicknameException.class);
        assertThatThrownBy(() -> Nickname.of("")).isInstanceOf(InvalidNicknameException.class);
        assertThatThrownBy(() -> Nickname.of(null)).isInstanceOf(InvalidNicknameException.class);
    }

    @Test
    void rejectsANameLongerThanTheColumn() {
        assertThat(Nickname.of("가".repeat(50)).value()).hasSize(50);
        assertThatThrownBy(() -> Nickname.of("가".repeat(51))).isInstanceOf(InvalidNicknameException.class);
    }

    @Test
    void suffixesStayWithinTheColumnLength() {
        Nickname atTheLimit = Nickname.of("가".repeat(50));

        assertThat(atTheLimit.withSuffix(2).value()).isEqualTo("가".repeat(49) + "2");
        assertThat(atTheLimit.withSuffix(10).value()).isEqualTo("가".repeat(48) + "10");
        assertThat(Nickname.of("재영").withSuffix(3).value()).isEqualTo("재영3");
    }
}
