package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.TOMORROW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.list.MyTeamRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamSchedulePage;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamSchedulePerson;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleScope;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;

/** 모임 화면 일정 칸과 내가 답할 것 — 보이는 것만, 줄마다 자리·인원·신청 수, 페이지 넘기기. */
class TeamScheduleListsTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();

    private Schedule at(int daysFromTomorrow, TeamAudience audience, Boolean applyOpen, UUID... targets) {
        return world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(
                        TeamScheduleWorld.meeting(TOMORROW.plusDays(daysFromTomorrow)),
                        TeamCategoryType.PLAIN,
                        audience,
                        List.of(targets),
                        applyOpen));
    }

    @Test
    void listsOnlyWhatEachPersonCanSeeWithTheirPlace() {
        Schedule open = at(0, TeamAudience.ALL, null);
        Schedule closed = at(1, TeamAudience.SELECTED, false, AMY);
        world.answer.answer(AMY, open.id(), TeamScheduleAnswer.JOIN);

        List<TeamScheduleRow> forBen = world.list
                .list(BEN, world.team, TeamScheduleScope.UPCOMING, null, 20)
                .content();
        List<TeamScheduleRow> forCreator = world.list
                .list(CREATOR, world.team, TeamScheduleScope.UPCOMING, null, 20)
                .content();
        List<TeamScheduleRow> forLeader = world.list
                .list(LEADER, world.team, TeamScheduleScope.UPCOMING, null, 20)
                .content();

        assertThat(forBen).extracting(row -> row.schedule().id()).containsExactly(open.id());
        assertThat(forBen.getFirst().myPlace()).isEqualTo(MyPlace.INVITED);
        assertThat(forBen.getFirst().participantCount()).isEqualTo(2);
        assertThat(forBen.getFirst().pendingApplications()).isNull();
        assertThat(forBen.getFirst().creatorName()).isEqualTo("민지");
        assertThat(forCreator).extracting(TeamScheduleRow::myPlace).containsExactly(MyPlace.CREATOR, MyPlace.CREATOR);
        assertThat(forCreator.getFirst().pendingApplications()).isZero();
        assertThat(forLeader).extracting(TeamScheduleRow::myPlace).containsExactly(MyPlace.INVITED, MyPlace.VIEW_ONLY);
        assertThat(world.list
                        .list(AMY, world.team, TeamScheduleScope.UPCOMING, null, 20)
                        .content())
                .extracting(TeamScheduleRow::myPlace)
                .containsExactly(MyPlace.PARTICIPANT, MyPlace.INVITED);
        assertThat(closed).isNotNull();
    }

    @Test
    void splitsUpcomingFromPastAndPagesWithACursor() {
        Schedule past = at(-5, TeamAudience.ALL, null);
        Schedule first = at(0, TeamAudience.ALL, null);
        Schedule second = at(1, TeamAudience.ALL, null);
        Schedule third = at(2, TeamAudience.ALL, null);

        TeamSchedulePage page = world.list.list(AMY, world.team, TeamScheduleScope.UPCOMING, null, 2);
        TeamSchedulePage next = world.list.list(AMY, world.team, TeamScheduleScope.UPCOMING, page.nextCursor(), 2);

        assertThat(page.content()).extracting(row -> row.schedule().id()).containsExactly(first.id(), second.id());
        assertThat(page.hasNext()).isTrue();
        assertThat(next.content()).extracting(row -> row.schedule().id()).containsExactly(third.id());
        assertThat(next.hasNext()).isFalse();
        assertThat(world.list
                        .list(AMY, world.team, TeamScheduleScope.PAST, null, 20)
                        .content())
                .extracting(row -> row.schedule().id())
                .containsExactly(past.id());
    }

    @Test
    void previewsTheOwnerFirstThenTheEarliestMembersUpToThree() {
        Schedule open = at(0, TeamAudience.ALL, null);
        Schedule alone = at(1, TeamAudience.ALL, null);
        UUID withdrawn = UUID.randomUUID();
        Stream.of(AMY, BEN, withdrawn).forEach(id -> world.members.join(open.id(), id, ScheduleRole.EDITOR));
        // 대역은 들어온 때가 모두 같아 id 차례가 들어온 차례다.
        List<UUID> earliest = Stream.of(AMY, BEN, withdrawn)
                .sorted(Comparator.naturalOrder())
                .limit(2)
                .toList();

        List<TeamScheduleRow> rows = world.list
                .list(LEADER, world.team, TeamScheduleScope.UPCOMING, null, 20)
                .content();

        TeamScheduleRow crowded = rows.getFirst();
        assertThat(crowded.participantCount()).isEqualTo(4);
        assertThat(crowded.participantPreview())
                .extracting(TeamSchedulePerson::userId)
                .containsExactly(CREATOR, earliest.get(0), earliest.get(1));
        assertThat(crowded.participantPreview().getFirst().name()).isEqualTo("민지");
        crowded.participantPreview().stream()
                .filter(person -> person.userId().equals(withdrawn))
                .forEach(person -> assertThat(person.name()).isNull());
        assertThat(rows.get(1).participantPreview()).containsExactly(new TeamSchedulePerson(CREATOR, "민지"));
        assertThat(alone.id()).isEqualTo(rows.get(1).schedule().id());
    }

    @Test
    void countsUpcomingDismissalsStillOpenToApplyRegardlessOfPaging() {
        Schedule first = world.selected(true, AMY);
        Schedule second = at(1, TeamAudience.SELECTED, true, AMY);
        Schedule third = at(2, TeamAudience.SELECTED, true, AMY);
        Schedule invited = at(3, TeamAudience.SELECTED, true, BEN);
        Schedule past = at(-5, TeamAudience.SELECTED, true, AMY);
        world.dismiss.dismiss(BEN, first.id());
        world.dismiss.dismiss(BEN, third.id());
        // 지난 일정과 신청 가능이 아닌 자리의 관심 없음 줄은 세지 않는다.
        world.records.dismiss(past.id(), BEN, TeamScheduleWorld.NOW);
        world.records.dismiss(invited.id(), BEN, TeamScheduleWorld.NOW);

        TeamSchedulePage page = world.list.list(BEN, world.team, TeamScheduleScope.UPCOMING, null, 1);
        TeamSchedulePage next = world.list.list(BEN, world.team, TeamScheduleScope.UPCOMING, page.nextCursor(), 1);
        TeamSchedulePage pastPage = world.list.list(BEN, world.team, TeamScheduleScope.PAST, null, 20);

        assertThat(page.dismissedCount()).isEqualTo(2);
        assertThat(next.dismissedCount()).isEqualTo(2);
        assertThat(pastPage.dismissedCount()).isEqualTo(2);
        assertThat(world.list
                        .list(AMY, world.team, TeamScheduleScope.UPCOMING, null, 20)
                        .dismissedCount())
                .isZero();
        assertThat(second).isNotNull();
    }

    @Test
    void refusesOutsidersAndHidesATeamPendingDeletion() {
        at(0, TeamAudience.ALL, null);

        assertThatThrownBy(() -> world.list.list(STRANGER, world.team, TeamScheduleScope.UPCOMING, null, 20))
                .isInstanceOf(TeamUnavailableException.class);

        world.teams.changeStatus(world.team, TeamLifecycle.PENDING_DELETE);

        assertThatThrownBy(() -> world.list.list(AMY, world.team, TeamScheduleScope.UPCOMING, null, 20))
                .isInstanceOf(TeamUnavailableException.class);
        assertThat(world.list
                        .list(LEADER, world.team, TeamScheduleScope.UPCOMING, null, 20)
                        .content())
                .isEmpty();
    }

    @Test
    void anAnniversaryIsVisibleToEveryTeammateEvenAfterTakingItOut() {
        Schedule birthday =
                world.create.create(CREATOR, world.team, TeamScheduleWorld.toAll(TeamCategoryType.ANNIVERSARY));
        world.deleteOrLeave.leave(AMY, birthday.id());

        assertThat(world.list
                        .list(AMY, world.team, TeamScheduleScope.UPCOMING, null, 20)
                        .content())
                .singleElement()
                .satisfies(row -> {
                    assertThat(row.myPlace()).isEqualTo(MyPlace.REMOVED);
                    assertThat(row.categoryType()).isEqualTo(TeamCategoryType.ANNIVERSARY);
                    assertThat(row.participantCount()).isEqualTo(3);
                });
    }

    @Test
    void collectsPendingInvitesAndReconfirmationsFromActiveTeamsOnly() {
        Schedule later = at(3, TeamAudience.ALL, null);
        Schedule sooner = at(1, TeamAudience.ALL, null);
        Schedule answered = at(0, TeamAudience.ALL, null);
        world.answer.answer(AMY, answered.id(), TeamScheduleAnswer.JOIN);
        world.records.save(TeamScheduleRequest.pending(
                answered.id(), AMY, TeamRequestKind.RECONFIRM, null, TeamScheduleWorld.NOW));

        List<MyTeamRequest> mine = world.requests.list(AMY);

        assertThat(mine)
                .extracting(item -> item.schedule().id())
                .containsExactly(answered.id(), sooner.id(), later.id());
        assertThat(mine.getFirst().request().kind()).isEqualTo(TeamRequestKind.RECONFIRM);
        assertThat(mine.get(1).team().name()).isEqualTo("디자인팀");
        assertThat(mine.get(1).creatorName()).isEqualTo("민지");
        assertThat(world.requests.list(CREATOR)).isEmpty();

        world.teams.changeStatus(world.team, TeamLifecycle.ARCHIVED);

        assertThat(world.requests.list(AMY)).isEmpty();
    }

    @Test
    void forgetsRequestsFromATeamThePersonLeft() {
        at(0, TeamAudience.ALL, null);
        world.teams.leave(world.team, BEN);

        assertThat(world.requests.list(BEN)).isEmpty();
    }
}
