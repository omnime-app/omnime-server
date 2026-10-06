package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_15;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_16;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_17;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.evening;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slot;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slots;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollBlock;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollPerson;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRecommendation;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;

/** 추천 시간(설계 5절) — 가능/일부만/안 됨, 가능 수 ↓·이른 시작 ↑, 0명 버림, 이어진 날. */
class TimePollRecommendationsTest {

    private final TimePollWorld world = new TimePollWorld();

    @Test
    void ranksBlocksByWhoCanMakeAllOfItThenByTheEarliestStart() {
        TimePoll poll = world.created();
        Map<UUID, Set<TimePollCell>> cells = new LinkedHashMap<>();
        cells.put(CREATOR, Set.copyOf(slots(OCT_15, 18, 0, 4)));
        cells.put(AMY, Set.copyOf(slots(OCT_15, 18, 0, 6)));
        cells.put(BEN, Set.copyOf(slots(OCT_15, 19, 0, 4)));

        List<TimePollRecommendation> top =
                TimePollRecommendations.of(poll, membersWithLeaderPending(), cells, Map.of());

        assertThat(top)
                .extracting(recommendation -> recommendation.block().start())
                .containsExactly(slot(OCT_15, 18, 0), slot(OCT_15, 19, 0), slot(OCT_15, 18, 30));
        assertThat(top.get(0).block().cells()).containsExactlyElementsOf(slots(OCT_15, 18, 0, 4));
        assertThat(people(top.get(0).available())).containsExactly(CREATOR, AMY);
        assertThat(people(top.get(0).partial())).containsExactly(BEN);
        assertThat(people(top.get(1).available())).containsExactly(AMY, BEN);
        assertThat(people(top.get(1).partial())).containsExactly(CREATOR);
        assertThat(people(top.get(2).available())).containsExactly(AMY);
        assertThat(people(top.get(2).partial())).containsExactly(CREATOR, BEN);
    }

    @Test
    void countsSomeoneWhoNeverPickedOrHadNothingAsUnavailable() {
        TimePoll poll = world.created();
        Map<UUID, Set<TimePollCell>> cells = Map.of(CREATOR, Set.copyOf(slots(OCT_15, 18, 0, 4)));

        List<TimePollRecommendation> top =
                TimePollRecommendations.of(poll, membersWithLeaderPending(), cells, Map.of(CREATOR, "민지"));

        assertThat(top).hasSize(1);
        assertThat(top.getFirst().available())
                .extracting(TimePollPerson::userId, TimePollPerson::name)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(CREATOR, "민지"));
        assertThat(top.getFirst().partial()).isEmpty();
    }

    @Test
    void dropsBlocksNobodyCanMakeWhole() {
        TimePoll poll = world.created();
        Map<UUID, Set<TimePollCell>> cells =
                Map.of(CREATOR, Set.copyOf(slots(OCT_15, 18, 0, 3)), AMY, Set.copyOf(slots(OCT_16, 18, 0, 1)));

        assertThat(TimePollRecommendations.of(poll, membersWithLeaderPending(), cells, Map.of()))
                .isEmpty();
    }

    @Test
    void offersEveryHalfHourStartWhoseDurationFitsTheWindow() {
        TimePoll poll = world.created();

        List<TimePollBlock> blocks = poll.blocks();

        assertThat(blocks).hasSize(3 * 5);
        assertThat(blocks.getFirst().start()).isEqualTo(slot(OCT_15, 18, 0));
        assertThat(blocks.get(4).start()).isEqualTo(slot(OCT_15, 20, 0));
        assertThat(blocks.get(4).last()).isEqualTo(slot(OCT_15, 21, 30));
        assertThat(poll.blockAt(slot(OCT_15, 20, 30))).isEmpty();
        assertThat(poll.blockAt(slot(OCT_17, 20, 0))).isPresent();
    }

    @Test
    void wholeDayBlocksAreRunsOfConsecutiveDaysInTheRange() {
        TimePoll poll = world.create.create(
                CREATOR,
                world.team,
                evening()
                        .range(OCT_15, OCT_15.plusDays(4))
                        .days(3, TimePollReply.of(days(OCT_15, OCT_16, OCT_17, OCT_15.plusDays(3))))
                        .build());
        Map<UUID, Set<TimePollCell>> cells = Map.of(
                CREATOR, Set.copyOf(days(OCT_15, OCT_16, OCT_17, OCT_15.plusDays(3))),
                AMY, Set.copyOf(days(OCT_16, OCT_17, OCT_15.plusDays(3), OCT_15.plusDays(4))),
                BEN, Set.copyOf(days(OCT_17)));

        List<TimePollRecommendation> top =
                TimePollRecommendations.of(poll, membersWithLeaderPending(), cells, Map.of());

        assertThat(poll.blocks()).hasSize(3);
        assertThat(top)
                .extracting(recommendation -> recommendation.block().start())
                .containsExactly(TimePollCell.day(OCT_16), TimePollCell.day(OCT_15), TimePollCell.day(OCT_17));
        assertThat(people(top.get(0).available())).containsExactly(CREATOR, AMY);
        assertThat(people(top.get(0).partial())).containsExactly(BEN);
        assertThat(top.get(0).block().cells()).containsExactlyElementsOf(days(OCT_16, OCT_17, OCT_15.plusDays(3)));
    }

    @Test
    void pickedDatesOnlyMakeABlockWhereTheyRunTogether() {
        LocalDate oct19 = OCT_15.plusDays(4);
        TimePoll poll = world.create.create(
                CREATOR,
                world.team,
                evening()
                        .dates(OCT_15, OCT_16, oct19)
                        .days(2, TimePollReply.of(days(OCT_15, OCT_16, oct19)))
                        .build());

        assertThat(poll.blocks()).extracting(TimePollBlock::start).containsExactly(TimePollCell.day(OCT_15));
        assertThat(TimePollRecommendations.of(
                        poll,
                        membersWithLeaderPending(),
                        Map.of(CREATOR, Set.copyOf(days(OCT_15, OCT_16, oct19))),
                        Map.of()))
                .singleElement()
                .satisfies(recommendation ->
                        assertThat(recommendation.block().cells()).containsExactlyElementsOf(days(OCT_15, OCT_16)));
    }

    /** 물어본 차례 — 만든 사람, 그다음 모임장(아직 안 고름), 현우, 서연. */
    private static List<TimePollMember> membersWithLeaderPending() {
        return List.of(
                TimePollMember.asked(CREATOR, TimePollJoinedVia.CREATED),
                TimePollMember.asked(LEADER, TimePollJoinedVia.ASKED),
                TimePollMember.asked(AMY, TimePollJoinedVia.ASKED),
                TimePollMember.asked(BEN, TimePollJoinedVia.ASKED));
    }

    private static List<UUID> people(List<TimePollPerson> persons) {
        return persons.stream().map(TimePollPerson::userId).toList();
    }

    private static List<TimePollCell> days(LocalDate... days) {
        Set<LocalDate> seen = new HashSet<>();
        return java.util.Arrays.stream(days)
                .filter(seen::add)
                .map(TimePollCell::day)
                .toList();
    }
}
