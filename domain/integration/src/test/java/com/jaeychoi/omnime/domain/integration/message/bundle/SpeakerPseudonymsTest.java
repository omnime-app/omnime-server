package com.jaeychoi.omnime.domain.integration.message.bundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/** 말한 사람은 묶음 안에서 처음 말한 차례대로 A, B, C …이고 같은 사람은 같은 글자다. */
class SpeakerPseudonymsTest {

    @Test
    void namesSpeakersInOrderOfFirstAppearanceAndKeepsTheSameLetterForTheSamePerson() {
        SpeakerPseudonyms pseudonyms =
                SpeakerPseudonyms.inOrderOfAppearance(List.of("U-kim", "U-lee", "U-kim", "U-park"));

        assertThat(List.of(pseudonyms.of("U-kim"), pseudonyms.of("U-lee"), pseudonyms.of("U-park")))
                .containsExactly("A", "B", "C");
    }

    /** 쓴 사람을 모르는 말도 한 사람이다 — 이름을 지어내지 않는다. */
    @Test
    void treatsAnUnknownSpeakerAsOnePerson() {
        List<String> speakers = new ArrayList<>();
        speakers.add("U-kim");
        speakers.add(null);
        speakers.add(null);

        SpeakerPseudonyms pseudonyms = SpeakerPseudonyms.inOrderOfAppearance(speakers);

        assertThat(pseudonyms.of(null)).isEqualTo("B");
    }

    @Test
    void goesOnWithTwoLettersPastZ() {
        SpeakerPseudonyms pseudonyms = SpeakerPseudonyms.inOrderOfAppearance(
                IntStream.range(0, 28).mapToObj(index -> "U" + index).toList());

        assertThat(List.of(pseudonyms.of("U25"), pseudonyms.of("U26"), pseudonyms.of("U27")))
                .containsExactly("Z", "AA", "AB");
    }

    @Test
    void refusesASpeakerWhoIsNotInTheBundle() {
        SpeakerPseudonyms pseudonyms = SpeakerPseudonyms.inOrderOfAppearance(List.of("U-kim"));

        assertThatThrownBy(() -> pseudonyms.of("U-stranger")).isInstanceOf(IllegalArgumentException.class);
    }
}
