package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/** 내보내기·가입 답은 사람 하나에만 맞을 때 카드가 된다 — 애매하면 맞추지 않는다. */
class MemberNamesTest {
    private final UUID minsu = UUID.randomUUID();
    private final UUID younghee = UUID.randomUUID();
    private final UUID youngsu = UUID.randomUUID();
    private final Map<UUID, String> people = Map.of(minsu, "민수", younghee, "김영희", youngsu, "박영수");

    @Test
    void anExactNameIgnoringSpacesAndHonorificsMatches() {
        assertThat(MemberNames.match("민수 님", people)).contains(minsu);
        assertThat(MemberNames.match("민수씨", people)).contains(minsu);
    }

    @Test
    void aPartOfOneNameMatchesThatPerson() {
        assertThat(MemberNames.match("영희", people)).contains(younghee);
    }

    @Test
    void aPartSharedByTwoOrNoNameMatchesNoOne() {
        assertThat(MemberNames.match("영", people)).isEmpty();
        assertThat(MemberNames.match("지수", people)).isEmpty();
        assertThat(MemberNames.match(" ", people)).isEmpty();
    }
}
