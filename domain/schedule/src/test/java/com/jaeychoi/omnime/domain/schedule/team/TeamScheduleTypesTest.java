package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.TOMORROW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.course.AddCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopDraft;
import com.jaeychoi.omnime.domain.schedule.course.CourseStopLimits;
import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.course.NotItineraryScheduleException;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.sharing.link.CreateShareLink;
import com.jaeychoi.omnime.domain.schedule.sharing.link.ShareLinkOptions;
import com.jaeychoi.omnime.domain.schedule.sharing.link.SharingAllowance;
import com.jaeychoi.omnime.domain.schedule.sharing.manage.StopSharing;
import com.jaeychoi.omnime.domain.schedule.sharing.together.InMemoryTogetherLedger;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherChallenges;
import com.jaeychoi.omnime.domain.schedule.sharing.together.TogetherEvents;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.usecase.ListOverdueSchedules;

/**
 * 모임 일정의 성격(2026-10-04 결정) — 성격이 일정에 적혀 있고, 성격으로 동작을 가르는 자리가 모임 일정에도 같은 답을 낸다. 모임
 * 표시({@code team})와 공유와의 경계도 여기서 본다.
 */
class TeamScheduleTypesTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();

    private Schedule typed(TeamCategoryType type, NewSchedule input) {
        return world.create.create(
                CREATOR, world.team, new NewTeamSchedule(input, type, TeamAudience.ALL, List.of(), null));
    }

    @Test
    void theScheduleTypeOfATeamScheduleIsItsOwnTypeForEveryone() {
        Schedule todo = typed(TeamCategoryType.TODO, TeamScheduleWorld.meeting(TOMORROW));

        assertThat(world.members.ownerCategoryTypesOf(List.of(todo.id()))).containsEntry(todo.id(), "TODO");
    }

    @Test
    void aTeamChallengeIsChallengedTogetherLikeASharedChallenge() {
        NewSchedule daily = new NewSchedule(
                "매일 걷기",
                null,
                TOMORROW,
                TOMORROW.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.DAILY,
                null);
        Schedule challenge = typed(TeamCategoryType.CHALLENGE, daily);
        Schedule plain = typed(TeamCategoryType.PLAIN, daily);
        world.answer.answer(AMY, challenge.id(), TeamScheduleAnswer.JOIN);
        world.answer.answer(AMY, plain.id(), TeamScheduleAnswer.JOIN);
        TogetherChallenges together = new TogetherChallenges(
                new InMemoryTogetherLedger(world.members),
                new InMemoryScheduleCompletions(),
                world.members,
                world.schedules,
                TogetherEvents.none(),
                world.clock);

        assertThat(together.isTogether(challenge)).isTrue();
        assertThat(together.isTogether(plain)).isFalse();
    }

    @Test
    void anOverdueTeamTodoShowsForTheCreatorAndEveryParticipantUntilAnyoneCompletesIt() {
        OffsetDateTime lastWeek = TOMORROW.minusDays(8);
        Schedule todo = typed(TeamCategoryType.TODO, TeamScheduleWorld.meeting(lastWeek));
        Schedule plain = typed(TeamCategoryType.PLAIN, TeamScheduleWorld.meeting(lastWeek));
        world.answer.answer(AMY, todo.id(), TeamScheduleAnswer.JOIN);
        world.answer.answer(AMY, plain.id(), TeamScheduleAnswer.JOIN);
        ListOverdueSchedules overdue = new ListOverdueSchedules(
                new SchedulesWithJoined(world.schedules, world.schedules, world.members, Set.of("TODO"), world.records),
                userId -> Set.of());
        OffsetDateTime today = TOMORROW.minusDays(1).truncatedTo(java.time.temporal.ChronoUnit.DAYS);

        assertThat(overdue.list(CREATOR, today).schedules())
                .extracting(Schedule::id)
                .containsExactly(todo.id());
        assertThat(overdue.list(CREATOR, today).total()).isEqualTo(1);
        assertThat(overdue.list(AMY, today).schedules())
                .extracting(Schedule::id)
                .containsExactly(todo.id());
        assertThat(overdue.list(BEN, today).schedules()).isEmpty();

        world.schedules.markCompleted(todo.id());

        assertThat(overdue.list(CREATOR, today).schedules()).isEmpty();
        assertThat(overdue.list(AMY, today).total()).isZero();
    }

    @Test
    void participantsEditTheCourseOfATeamItinerary() {
        Schedule trip = typed(TeamCategoryType.ITINERARY, TeamScheduleWorld.meeting(TOMORROW));
        Schedule plain = typed(TeamCategoryType.PLAIN, TeamScheduleWorld.meeting(TOMORROW));
        ItineraryCategories itineraries = new ItineraryCategories() {
            @Override
            public Set<UUID> idsFor(UUID userId) {
                return Set.of();
            }

            @Override
            public boolean isTeamItinerary(UUID scheduleId) {
                return world.records
                        .teamOf(scheduleId)
                        .map(team -> team.categoryType() == TeamCategoryType.ITINERARY)
                        .orElse(false);
            }
        };
        AddCourseStops add = new AddCourseStops(
                world.schedules,
                itineraries,
                new InMemoryCourseStops(),
                new CourseStopLimits(3, 10, 100, 200),
                world.clock);
        CourseStopDraft lunch = new CourseStopDraft(LocalDate.parse("2026-10-05"), null, "점심", null, null);

        assertThat(add.add(CREATOR, trip.id(), List.of(lunch))).hasSize(1);
        assertThat(itineraries.isItinerary(CREATOR, trip)).isTrue();
        assertThatThrownBy(() -> add.add(CREATOR, plain.id(), List.of(lunch)))
                .isInstanceOf(NotItineraryScheduleException.class);
    }

    @Test
    void badgesCarryTheTeamThePlaceTheTypeAndWaitingReconfirmations() {
        Schedule review = typed(TeamCategoryType.TODO, TeamScheduleWorld.meeting(TOMORROW));
        Schedule mine = world.schedules.save(Schedule.create(AMY, TeamScheduleWorld.meeting(TOMORROW)));
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);
        world.records.save(
                TeamScheduleRequest.pending(review.id(), AMY, TeamRequestKind.RECONFIRM, null, TeamScheduleWorld.NOW));
        TeamScheduleBadges badges = new TeamScheduleBadges(world.records, world.teams);

        Map<UUID, TeamBadge> listed = badges.badgesOf(AMY, List.of(review, mine));

        assertThat(listed).containsOnlyKeys(review.id());
        TeamBadge badge = listed.get(review.id());
        assertThat(badge.teamId()).isEqualTo(world.team);
        assertThat(badge.name()).isEqualTo("디자인팀");
        assertThat(badge.color()).isEqualTo("#6366F2");
        assertThat(badge.myPlace()).isEqualTo(MyPlace.PARTICIPANT);
        assertThat(badge.categoryType()).isEqualTo(TeamCategoryType.TODO);
        assertThat(badge.reconfirm().series()).isTrue();
        assertThat(badge.pendingApplications()).isNull();
        assertThat(badges.badgesOf(CREATOR, List.of(review)).get(review.id()).myPlace())
                .isEqualTo(MyPlace.CREATOR);
    }

    @Test
    void theCreatorsDetailBadgeCountsWaitingApplications() {
        Schedule review = world.selected(true, AMY);
        world.apply.apply(BEN, review.id());
        TeamScheduleBadges badges = new TeamScheduleBadges(world.records, world.teams);

        assertThat(badges.badgeOf(
                                CREATOR,
                                review.id(),
                                world.access.of(CREATOR, review.id()).teamPlace())
                        .orElseThrow()
                        .pendingApplications())
                .isEqualTo(1);
        assertThat(badges.badgeOf(
                                BEN,
                                review.id(),
                                world.access.of(BEN, review.id()).teamPlace())
                        .orElseThrow()
                        .myPlace())
                .isEqualTo(MyPlace.APPLIED);
        assertThat(badges.badgeOf(CREATOR, review.id(), java.util.Optional.empty()))
                .isEmpty();
    }

    @Test
    void aTeamScheduleCannotBeSharedByLinkNorStopSharing() {
        Schedule review = world.plainToAll();
        world.answer.answer(AMY, review.id(), TeamScheduleAnswer.JOIN);
        CreateShareLink createLink = new CreateShareLink(
                world.access,
                world.links,
                ownerId -> new SharingAllowance(
                        3, 10, List.of(Duration.ofDays(1)), 3, List.of(ScheduleRole.values()), true, true),
                world.clock);
        StopSharing stop = new StopSharing(world.access, world.links);

        assertThatThrownBy(() -> createLink.create(
                        CREATOR, review.id(), ShareLinkOptions.of(ScheduleRole.VIEWER, Duration.ofDays(1))))
                .isInstanceOf(TeamScheduleNotShareableException.class);
        assertThatThrownBy(() -> stop.stop(CREATOR, review.id())).isInstanceOf(TeamScheduleNotShareableException.class);
        assertThat(world.members.membersOf(review.id())).hasSize(1);
    }
}
