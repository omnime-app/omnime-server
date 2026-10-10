package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.toAll;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.toSelected;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.block.BlockPairEvent;
import com.jaeychoi.omnime.domain.schedule.block.BlockPairQueries;
import com.jaeychoi.omnime.domain.schedule.block.SeparateBlockedPair;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.InvalidTeamScheduleException;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.InMemoryTimePolls;

/**
 * 차단과 모임 일정 — 새 일정의 대상에서 처음부터 빼기(S5), 상대가 만든 일정은 참석자가 아니면 보이지 않기(S1′·N3), 차단할 때 고른 일정만
 * 정리하기(S1·S2·B6), 기다리는 요청 닫기(S1′·S2′).
 */
class TeamScheduleBlockTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();
    private final Set<List<UUID>> blocked = new HashSet<>();
    private final BlockedPeople people = userId -> {
        Set<UUID> apart = new HashSet<>();
        blocked.forEach(pair -> {
            if (pair.get(0).equals(userId)) {
                apart.add(pair.get(1));
            }
            if (pair.get(1).equals(userId)) {
                apart.add(pair.get(0));
            }
        });
        return apart;
    };
    private final CreateTeamSchedule create = new CreateTeamSchedule(
            world.schedules, world.teams, world.records, world.links, world.events, people, world.clock);
    private final ResolveScheduleAccess access =
            new ResolveScheduleAccess(world.members, world.records, world.teams, people);

    /** S5 — 멤버 모두에게 보내도 차단 관계인 멤버에게는 처음부터 요청이 가지 않는다. 기념일도 같다. */
    @Test
    void aNewScheduleForTheWholeTeamSkipsTheBlockedPair() {
        blocked.add(List.of(AMY, CREATOR));

        Schedule plain = create.create(CREATOR, world.team, toAll(TeamCategoryType.PLAIN));
        Schedule anniversary = create.create(CREATOR, world.team, toAll(TeamCategoryType.ANNIVERSARY));

        assertThat(world.records.requestsOf(plain.id(), AMY)).isEmpty();
        assertThat(world.records.requestsOf(plain.id(), BEN)).hasSize(1);
        assertThat(world.members.find(anniversary.id(), AMY)).isEmpty();
        assertThat(world.members.find(anniversary.id(), BEN)).isPresent();
    }

    @Test
    void aBlockedPersonPickedByHandIsDroppedAndNobodyLeftIsAnEmptyChoice() {
        blocked.add(List.of(CREATOR, AMY));

        Schedule picked = create.create(CREATOR, world.team, toSelected(true, AMY, BEN));

        assertThat(world.records.requestsOf(picked.id(), AMY)).isEmpty();
        assertThat(world.records.requestsOf(picked.id(), BEN)).hasSize(1);
        assertThatThrownBy(() -> create.create(CREATOR, world.team, toSelected(true, AMY)))
                .isInstanceOfSatisfying(InvalidTeamScheduleException.class, rejected -> assertThat(rejected.reason())
                        .isEqualTo(InvalidTeamScheduleException.Reason.TARGETS_EMPTY));
    }

    /** S1′·N3 — 상대가 만든 일정은 신청할 수 있는 자리로도 열리지 않는다. 지운 일정처럼 404다. */
    @Test
    void theirScheduleIsInvisibleUnlessIAmAParticipant() {
        Schedule open = world.plainToAll();
        world.answer.answer(AMY, open.id(), TeamScheduleAnswer.JOIN);
        Schedule other = world.plainToAll();
        blocked.add(List.of(AMY, CREATOR));

        assertThat(access.of(AMY, open.id()).teamPlace()).contains(MyPlace.PARTICIPANT);
        assertThatThrownBy(() -> access.of(AMY, other.id())).isInstanceOf(ScheduleNotFoundException.class);
        assertThat(access.of(BEN, other.id()).teamPlace()).contains(MyPlace.INVITED);
        assertThat(access.of(LEADER, other.id()).teamPlace()).isPresent();
    }

    /** S1·S2·B6 — 고른 것만 정리하고 나머지는 둘 다 참석자로 남는다. 기다리던 요청은 묻지 않고 닫힌다. */
    @Test
    void separatesOnlyTheChosenSchedulesAndClosesPendingInvites() {
        Schedule theirsCancel = world.plainToAll();
        Schedule theirsKeep = world.plainToAll();
        Schedule theirsPending = world.plainToAll();
        world.answer.answer(AMY, theirsCancel.id(), TeamScheduleAnswer.JOIN);
        world.answer.answer(AMY, theirsKeep.id(), TeamScheduleAnswer.JOIN);
        SeparateBlockedPair separate = separate();

        assertThat(separate.upcoming(CREATOR, AMY))
                .extracting(BlockPairEvent::scheduleId)
                .containsExactlyInAnyOrder(theirsCancel.id(), theirsKeep.id());

        separate.part(AMY, CREATOR, Set.of(theirsCancel.id()), Set.of());

        assertThat(world.members.find(theirsCancel.id(), AMY)).isEmpty();
        assertThat(world.members.find(theirsKeep.id(), AMY)).isPresent();
        assertThat(world.records.requestsOf(theirsPending.id(), AMY))
                .singleElement()
                .satisfies(request -> assertThat(request.status()).isEqualTo(TeamRequestStatus.CANCELED));
    }

    @Test
    void removingThemFromMyScheduleClosesTheirAnswerToo() {
        Schedule mine = world.plainToAll();
        world.answer.answer(AMY, mine.id(), TeamScheduleAnswer.JOIN);

        separate().part(CREATOR, AMY, Set.of(), Set.of(mine.id()));

        assertThat(world.members.find(mine.id(), AMY)).isEmpty();
        assertThat(world.records.requestsOf(mine.id(), AMY))
                .singleElement()
                .satisfies(request -> assertThat(request.status()).isEqualTo(TeamRequestStatus.CANCELED));
    }

    private SeparateBlockedPair separate() {
        BlockPairQueries queries = new BlockPairQueries() {
            @Override
            public List<UUID> sharedSchedules(UUID owner, UUID member) {
                return world.records.allTeams().stream()
                        .map(ScheduleTeam::scheduleId)
                        .filter(id ->
                                world.schedules.findByIdAndUserId(id, owner).isPresent())
                        .filter(id -> world.members.find(id, member).isPresent())
                        .toList();
            }

            @Override
            public int closePendingRequestsBetween(UUID a, UUID b, Instant at) {
                int closed = 0;
                for (ScheduleTeam team : world.records.allTeams()) {
                    UUID owner = team.ownerId();
                    UUID other = owner.equals(a) ? b : owner.equals(b) ? a : null;
                    if (other == null) {
                        continue;
                    }
                    for (TeamScheduleRequest request : world.records.requestsOf(team.scheduleId(), other)) {
                        if (request.status() == TeamRequestStatus.PENDING
                                && request.kind() != TeamRequestKind.RECONFIRM) {
                            world.records.save(request.decided(TeamRequestStatus.CANCELED, null, at));
                            closed++;
                        }
                    }
                }
                return closed;
            }

            @Override
            public List<UUID> livePollsAsking(UUID creator, UUID member) {
                return List.of();
            }
        };
        return new SeparateBlockedPair(
                queries,
                world.schedules,
                world.overrides,
                world.records,
                world.deleteOrLeave,
                world.links,
                AfterSomeoneLeft.nothing(),
                new InMemoryTimePolls(),
                world.clock);
    }
}
