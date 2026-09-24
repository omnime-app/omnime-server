package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

/** "없다"를 "바꿀 수 없다"로 바꿔 말하는 한 줄이라, 닮은 것이 아니라 같은 이름일 때만 맞다고 한다. */
class BlockedMatchTest {

    @Test
    void matchesTheSameNameIgnoringCaseSpacesAndPunctuation() {
        assertThat(BlockedMatch.imported("PT 예약", "네이버 예약").isNamedBy("pt예약")).isTrue();
        assertThat(BlockedMatch.holiday("어린이날").isNamedBy("어린이 날!")).isTrue();
    }

    @Test
    void matchesWhenOneNameHoldsTheOther() {
        assertThat(BlockedMatch.holiday("추석").isNamedBy("추석 연휴")).isTrue();
        assertThat(BlockedMatch.imported("강남 헤어살롱 예약", null).isNamedBy("헤어살롱 예약"))
                .isTrue();
    }

    @Test
    void doesNotMatchOnASingleSharedCharacter() {
        assertThat(BlockedMatch.holiday("설날").isNamedBy("설")).isFalse();
    }

    @Test
    void doesNotMatchADifferentName() {
        assertThat(BlockedMatch.holiday("개천절").isNamedBy("팀 워크숍")).isFalse();
        assertThat(BlockedMatch.holiday("개천절").isNamedBy(null)).isFalse();
    }

    @Test
    void keepsTheProviderOnlyForImportedSchedules() {
        assertThat(new BlockedMatch(BlockedMatch.Kind.HOLIDAY, "추석", "네이버 예약").provider())
                .isNull();
        assertThat(BlockedMatch.imported("예약", " 네이버 예약 ").provider()).isEqualTo("네이버 예약");
    }
}
