package com.jaeychoi.omnime.domain.roster.template;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InMemoryRosterTemplates;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException;
import com.jaeychoi.omnime.domain.roster.InvalidRosterException.Reason;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;

/** 근무 규칙 만들기·고치기·지우기 — 모임장만, 짝은 모임 멤버만, 지우면 보이지 않는다. */
class RosterTemplateUseCasesTest {

    private static final Instant NOW = Instant.parse("2026-11-20T03:00:00Z");

    private final UUID teamId = UUID.randomUUID();
    private final UUID owner = UUID.randomUUID();
    private final UUID haeun = UUID.randomUUID();
    private final UUID seoyeon = UUID.randomUUID();
    private final InMemoryRosterTemplates templates = new InMemoryRosterTemplates();
    private final FixedRosterTeams teams = new FixedRosterTeams().team(teamId, owner, Set.of(owner, haeun, seoyeon));
    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final SaveRosterTemplate save = new SaveRosterTemplate(templates, teams, clock);
    private final ListRosterTemplates list = new ListRosterTemplates(templates, teams);
    private final DeleteRosterTemplate delete = new DeleteRosterTemplate(templates, teams, clock);

    @Test
    void createsEditsAndSoftDeletes() {
        RosterTemplate created = save.create(owner, teamId, "  카페 기본 ", RosterFixtures.cafe());

        RosterTemplate edited =
                save.edit(owner, teamId, created.id(), "연말 성수기", RosterFixtures.cafe(List.of(), List.of()));
        assertThat(created.name()).isEqualTo("카페 기본");
        assertThat(list.get(owner, teamId, created.id())).isEqualTo(edited);
        assertThat(edited.body().conditions()).isEmpty();

        delete.delete(owner, teamId, created.id());
        assertThat(list.list(owner, teamId)).isEmpty();
        assertThatThrownBy(() -> list.get(owner, teamId, created.id()))
                .isInstanceOf(RosterTemplateNotFoundException.class);
        assertThatThrownBy(() -> delete.delete(owner, teamId, created.id()))
                .isInstanceOf(RosterTemplateNotFoundException.class);
    }

    @Test
    void pairsMustBeTeamMembers() {
        Pair inside = new Pair(PairKind.TOGETHER, haeun, seoyeon, null, null, true);
        Pair outside = new Pair(PairKind.APART, haeun, UUID.randomUUID(), null, null, true);

        assertThat(save.create(owner, teamId, "짝", RosterFixtures.cafe(null, List.of(inside)))
                        .body()
                        .pairs())
                .containsExactly(inside);
        assertThatThrownBy(() -> save.create(owner, teamId, "짝", RosterFixtures.cafe(null, List.of(outside))))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NOT_TEAM_MEMBER));
    }

    @Test
    void refusesABlankNameAndNonOwners() {
        assertThatThrownBy(() -> save.create(owner, teamId, " ", RosterFixtures.cafe()))
                .isInstanceOfSatisfying(InvalidRosterException.class, e -> assertThat(e.reason())
                        .isEqualTo(Reason.NAME_BLANK));
        assertThatThrownBy(() -> save.create(haeun, teamId, "카페", RosterFixtures.cafe()))
                .isInstanceOf(FixedRosterTeams.NotOwner.class);
        assertThatThrownBy(() -> list.list(haeun, teamId)).isInstanceOf(FixedRosterTeams.NotOwner.class);
    }
}
