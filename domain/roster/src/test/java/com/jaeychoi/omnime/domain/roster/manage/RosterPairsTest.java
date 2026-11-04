package com.jaeychoi.omnime.domain.roster.manage;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.Roster;
import com.jaeychoi.omnime.domain.roster.RosterFixtures;
import com.jaeychoi.omnime.domain.roster.rules.Pair;
import com.jaeychoi.omnime.domain.roster.rules.PairKind;
import com.jaeychoi.omnime.domain.roster.template.RosterTemplate;

/**
 * 근무표의 짝은 그 근무표의 근무 멤버끼리다(임시 멤버 서버 2, 11-04). 근무 규칙(틀)의 짝은 회원 번호이고, 만들 때 둘 다 근무할 멤버인 짝만
 * 근무 멤버 번호로 옮겨 담는다. 나중에 든 사람의 짝은 근무 규칙에서 다시 담는다.
 */
class RosterPairsTest {

    private final RosterWorld world = new RosterWorld();
    private final UUID a = world.people.get(0);
    private final UUID b = world.people.get(1);
    private final UUID c = world.people.get(2);
    private final UUID d = world.people.get(3);

    @Test
    void creatingARosterKeepsOnlyTemplatePairsBetweenItsMembers() {
        RosterTemplate template = template(List.of(
                new Pair(PairKind.TOGETHER, a, b, null, null, true),
                new Pair(PairKind.APART, a, d, null, null, true),
                new Pair(PairKind.APART, b, c, RosterWorld.DEC_1, RosterWorld.DEC_1.plusDays(3), false)));

        Roster roster = create(template, a, b, c);

        assertThat(world.view.get(world.owner, roster.id()).roster().rules().pairs())
                .containsExactly(
                        new Pair(PairKind.TOGETHER, member(roster, a), member(roster, b), null, null, true),
                        new Pair(
                                PairKind.APART,
                                member(roster, b),
                                member(roster, c),
                                RosterWorld.DEC_1,
                                RosterWorld.DEC_1.plusDays(3),
                                false));
    }

    @Test
    void addingAMemberLaterCopiesTheirTemplatePairsWithMembersOnly() {
        RosterTemplate template = template(List.of(
                new Pair(PairKind.TOGETHER, a, b, null, null, true),
                new Pair(PairKind.APART, a, c, null, null, true),
                new Pair(PairKind.TOGETHER, c, d, null, null, true)));
        Roster roster = create(template, a, b);

        world.members.put(world.owner, roster.id(), world.barista(c));

        assertThat(pairsOf(roster))
                .as("c가 든 짝 중 상대도 근무할 멤버인 것(a)만 — d는 아직 멤버가 아니다")
                .containsExactly(
                        new Pair(PairKind.TOGETHER, member(roster, a), member(roster, b), null, null, true),
                        new Pair(PairKind.APART, member(roster, a), member(roster, c), null, null, true));

        world.members.put(world.owner, roster.id(), world.barista(d));
        world.members.put(world.owner, roster.id(), world.barista(c));

        assertThat(pairsOf(roster))
                .as("d가 들면 c-d를 더하고, 이미 있는 c를 다시 고쳐도 겹쳐 담지 않는다")
                .containsExactly(
                        new Pair(PairKind.TOGETHER, member(roster, a), member(roster, b), null, null, true),
                        new Pair(PairKind.APART, member(roster, a), member(roster, c), null, null, true),
                        new Pair(PairKind.TOGETHER, member(roster, c), member(roster, d), null, null, true));
    }

    @Test
    void copiesFromTheTemplatesCurrentVersionAndNothingOnceItIsDeleted() {
        RosterTemplate template = template(List.of());
        Roster roster = create(template, a, b);
        world.templates.update(template.edited(
                "짝 있는 판",
                RosterFixtures.cafe(null, List.of(new Pair(PairKind.APART, c, a, null, null, true))),
                RosterWorld.NOW));

        world.members.put(world.owner, roster.id(), world.barista(c));

        assertThat(pairsOf(roster))
                .containsExactly(new Pair(PairKind.APART, member(roster, c), member(roster, a), null, null, true));

        world.templates.softDelete(world.teamId, template.id(), RosterWorld.NOW);
        world.members.put(world.owner, roster.id(), world.barista(d));

        assertThat(pairsOf(roster)).hasSize(1);
    }

    @Test
    void anApartPairIsTheSamePairInEitherOrder() {
        RosterTemplate template = template(List.of(
                new Pair(PairKind.APART, b, a, null, null, true), new Pair(PairKind.APART, a, b, null, null, false)));
        Roster roster = create(template, a);

        world.members.put(world.owner, roster.id(), world.barista(b));

        assertThat(pairsOf(roster))
                .containsExactly(new Pair(PairKind.APART, member(roster, b), member(roster, a), null, null, true));
    }

    @Test
    void removingAMemberBeforePublishDropsTheirPairs() {
        RosterTemplate template = template(List.of(
                new Pair(PairKind.TOGETHER, a, b, null, null, true), new Pair(PairKind.APART, b, c, null, null, true)));
        Roster roster = create(template, a, b, c);
        UUID memberB = member(roster, b);

        world.members.remove(world.owner, roster.id(), c);

        assertThat(pairsOf(roster))
                .containsExactly(new Pair(PairKind.TOGETHER, member(roster, a), memberB, null, null, true));
    }

    private RosterTemplate template(List<Pair> pairs) {
        RosterTemplate template = RosterTemplate.create(
                world.teamId, world.owner, "짝 규칙", RosterFixtures.cafe(null, pairs), RosterWorld.NOW);
        world.templates.insert(template);
        return template;
    }

    private Roster create(RosterTemplate template, UUID... people) {
        return world.create.create(
                world.owner,
                world.teamId,
                new NewRoster(
                        "12월 근무표",
                        RosterWorld.DEC_1,
                        RosterWorld.DEC_1.plusDays(30),
                        com.jaeychoi.omnime.domain.roster.RosterMode.DIRECT,
                        template.id(),
                        null,
                        java.util.Arrays.stream(people).map(world::barista).toList(),
                        List.of()));
    }

    private List<Pair> pairsOf(Roster roster) {
        return world.view.get(world.owner, roster.id()).roster().rules().pairs();
    }

    private UUID member(Roster roster, UUID userId) {
        return world.member(roster.id(), userId);
    }
}
