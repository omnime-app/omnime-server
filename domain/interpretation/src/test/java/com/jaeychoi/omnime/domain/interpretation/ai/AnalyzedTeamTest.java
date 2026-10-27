package com.jaeychoi.omnime.domain.interpretation.ai;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.proposal.AskedTeamSettings;

/** 모임 일정 분석의 새 일정은 분석한 일정의 참여자·참여자 수정 허용을 잇는다(2026-10-28 결정). */
class AnalyzedTeamTest {
    private final UUID team = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();
    private final UUID minji = UUID.randomUUID();
    private final UUID seojun = UUID.randomUUID();
    private final UUID blocked = UUID.randomUUID();
    /** 고를 수 있는 멤버 — 나와 차단 사이는 이미 빠져 있다. */
    private final List<AskedTeamMembers.Member> pickable =
            List.of(new AskedTeamMembers.Member(minji, "민지"), new AskedTeamMembers.Member(seojun, "서준"));

    @Test
    void participantsCarryOverButOnlyThoseStillPickable() {
        AnalyzedTeam analyzed = new AnalyzedTeam(team, false, List.of(me, minji, blocked), true);

        AskedTeamSettings settings = analyzed.settingsFor("TODO", pickable);

        assertThat(settings.everyone()).isFalse();
        assertThat(settings.memberIds()).containsExactly(minji);
        assertThat(settings.categoryType()).isEqualTo("TODO");
        assertThat(settings.participantsCanEdit()).isTrue();
        assertThat(settings.applyOpen()).isFalse();
        assertThat(settings.unmatchedNames()).isEmpty();
    }

    @Test
    void aScheduleForEveryoneStaysForEveryone() {
        AskedTeamSettings settings = new AnalyzedTeam(team, true, List.of(), false).settingsFor("PLAIN", pickable);

        assertThat(settings.everyone()).isTrue();
        assertThat(settings.memberIds()).isEmpty();
        assertThat(settings.participantsCanEdit()).isFalse();
    }

    @Test
    void anAnniversaryIsAlwaysForEveryoneAndAnUnknownKindIsPlain() {
        AnalyzedTeam analyzed = new AnalyzedTeam(team, false, List.of(minji), false);

        assertThat(analyzed.settingsFor("ANNIVERSARY", pickable).everyone()).isTrue();
        assertThat(analyzed.settingsFor("SOMETHING", pickable).categoryType()).isEqualTo("PLAIN");
    }
}
