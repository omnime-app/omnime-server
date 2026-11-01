package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.NOW;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.TOMORROW;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.meeting;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMember;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.handover.DetachedSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.HandoverCandidates;
import com.jaeychoi.omnime.domain.schedule.team.handover.LeaveForecast;
import com.jaeychoi.omnime.domain.schedule.team.handover.UpcomingSchedule;
import com.jaeychoi.omnime.domain.schedule.team.list.MyTeamRequest;
import com.jaeychoi.omnime.domain.schedule.team.list.TeamScheduleRow;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;

/**
 * 모임 쪽 창구를 채우는 일정 쪽 규칙 — 앞으로 일정(반복 포함·숨김 제외)과 가장 늦은 끝, 나가기 전 관리자 후보, 떠나는 사람의 일정
 * 정리(고른 관리자·가장 먼저 참여한 사람·참여자 없으면 삭제·지난 일정은 자동), 숨김·완전 삭제.
 */
class TeamScheduleHandoverTest {

    private static final OffsetDateTime LAST_WEEK = OffsetDateTime.parse("2026-09-27T10:00:00+09:00");

    private final TeamScheduleWorld world = new TeamScheduleWorld();

    @Test
    void upcomingCountsFutureAndStillRunningRecurringSchedulesButNotPastOnes() {
        Schedule future = created(CREATOR, meeting(TOMORROW));
        Schedule past = created(CREATOR, meeting(LAST_WEEK));
        Schedule daily = created(CREATOR, recurring(LAST_WEEK, null));
        Schedule finished = created(CREATOR, recurring(LAST_WEEK.minusDays(30), LAST_WEEK.minusDays(20)));

        List<UpcomingSchedule> upcoming = world.upcoming.of(world.team);

        assertThat(upcoming)
                .extracting(UpcomingSchedule::scheduleId)
                .containsExactlyInAnyOrder(future.id(), daily.id())
                .doesNotContain(past.id(), finished.id());
        assertThat(upcoming)
                .filteredOn(schedule -> schedule.scheduleId().equals(daily.id()))
                .singleElement()
                .satisfies(schedule -> {
                    assertThat(schedule.startAt())
                            .as("the next occurrence, not the first one")
                            .isEqualTo(Instant.parse("2026-10-05T01:00:00Z"));
                    assertThat(schedule.ownerId()).isEqualTo(CREATOR);
                    assertThat(schedule.isEndless()).isTrue();
                });
    }

    @Test
    void hiddenSchedulesAreNotUpcomingUntilTheTeamIsRestored() {
        Schedule future = created(CREATOR, meeting(TOMORROW));

        world.records.hideTeam(world.team, NOW);

        assertThat(world.upcoming.of(world.team)).isEmpty();
        assertThat(world.records.teamOf(future.id()).orElseThrow().hiddenAt()).isEqualTo(NOW);

        world.records.unhideTeam(world.team);

        assertThat(world.upcoming.of(world.team))
                .extracting(UpcomingSchedule::scheduleId)
                .containsExactly(future.id());
    }

    @Test
    void latestEndIsEndlessWhenARecurringScheduleNeverEnds() {
        created(CREATOR, meeting(TOMORROW));

        assertThat(world.upcoming.latestEndingOf(world.team).orElseThrow().endsAt())
                .isEqualTo(TOMORROW.plusHours(1).toInstant());

        created(CREATOR, recurring(LAST_WEEK, OffsetDateTime.parse("2026-12-01T00:00:00+09:00")));

        assertThat(world.upcoming.latestEndingOf(world.team).orElseThrow().endsAt())
                .isAfterOrEqualTo(Instant.parse("2026-12-01T02:00:00Z"));

        created(CREATOR, recurring(LAST_WEEK, null));

        assertThat(world.upcoming.latestEndingOf(world.team).orElseThrow().isEndless())
                .isTrue();
    }

    @Test
    void noUpcomingScheduleMeansNoLatestEnd() {
        created(CREATOR, meeting(LAST_WEEK));

        assertThat(world.upcoming.latestEndingOf(world.team)).isEmpty();
    }

    @Test
    void handoverCandidatesAreThatSchedulesParticipantsInJoiningOrder() {
        Schedule review = created(CREATOR, meeting(TOMORROW));
        join(BEN, review);
        join(AMY, review);
        created(CREATOR, meeting(TOMORROW.plusDays(1)));
        Schedule past = created(CREATOR, meeting(LAST_WEEK));
        world.members.join(past.id(), AMY, ScheduleRole.EDITOR);
        Schedule others = created(LEADER, meeting(TOMORROW));
        join(AMY, others);

        List<HandoverCandidates> handovers = world.upcoming.handoversOf(world.team, CREATOR);

        assertThat(handovers).singleElement().satisfies(handover -> {
            assertThat(handover.scheduleId()).isEqualTo(review.id());
            assertThat(handover.title()).isEqualTo("디자인 리뷰");
            assertThat(handover.candidates()).containsExactly(BEN, AMY);
        });
    }

    @Test
    void theLeaveForecastCountsWhatLeavingWillDoWithoutChangingAnything() {
        Schedule review = created(CREATOR, meeting(TOMORROW));
        join(BEN, review);
        Schedule lonely = created(CREATOR, meeting(TOMORROW.plusDays(1)));
        Schedule past = created(CREATOR, meeting(LAST_WEEK));
        world.members.join(past.id(), AMY, ScheduleRole.EDITOR);
        created(CREATOR, meeting(LAST_WEEK.plusDays(1)));
        Schedule joined = created(LEADER, meeting(TOMORROW));
        join(CREATOR, joined);
        Schedule unanswered = created(LEADER, meeting(TOMORROW.plusDays(2)));

        LeaveForecast forecast = world.upcoming.leaveForecastOf(world.team, CREATOR);

        assertThat(forecast.leavingCalendar())
                .as("4 made + 1 joined, not the unanswered invite")
                .isEqualTo(5);
        assertThat(forecast.needsManager()).singleElement().satisfies(handover -> {
            assertThat(handover.scheduleId()).isEqualTo(review.id());
            assertThat(handover.candidates()).containsExactly(BEN);
        });
        assertThat(forecast.deletedOnLeave())
                .extracting(UpcomingSchedule::scheduleId)
                .containsExactly(lonely.id());
        assertThat(forecast.autoHandedOver()).isEqualTo(1);
        assertThat(world.schedules.findById(lonely.id())).isPresent();
        assertThat(world.requestsOf(CREATOR, unanswered)).isNotEmpty();
    }

    @Test
    void theChosenManagerBecomesTheOwnerWithTheirRemindersAndTheLeaverDropsOut() {
        Schedule review = created(CREATOR, meeting(TOMORROW));
        join(AMY, review);
        join(BEN, review);
        world.members.savePreferences(review.id(), BEN, null, List.of(30, 5));
        world.records.save(TeamScheduleRequest.pending(review.id(), BEN, TeamRequestKind.RECONFIRM, null, NOW));
        world.records.skip(review.id(), BEN, LocalDate.parse("2026-10-05"));

        assertThat(world.records.teamOf(review.id()).orElseThrow().handedOver()).isFalse();

        world.events.seen.clear();
        DetachedSchedules detached = world.detach.detach(world.team, CREATOR, Map.of(review.id(), BEN));
        world.teams.leave(world.team, CREATOR);

        assertThat(detached.handedOver()).containsExactly(Map.entry(review.id(), BEN));
        Schedule owned = world.schedules.findById(review.id()).orElseThrow();
        assertThat(owned.userId()).isEqualTo(BEN);
        assertThat(owned.reminderMinutesBeforeList()).containsExactly(30, 5);
        assertThat(world.members.membersOf(review.id()))
                .extracting(ScheduleMember::userId)
                .containsExactly(AMY);
        assertThat(world.placeOf(BEN, review)).isEqualTo(MyPlace.CREATOR);
        assertThat(world.access.of(BEN, review.id()).isOwner()).isTrue();
        assertThat(world.records.teamOf(review.id()).orElseThrow().ownerId()).isEqualTo(BEN);
        assertThat(world.records.teamOf(review.id()).orElseThrow().handedOverAt())
                .isEqualTo(NOW);
        assertThat(world.requestsOf(BEN, review))
                .filteredOn(request -> request.kind() == TeamRequestKind.RECONFIRM)
                .extracting(TeamScheduleRequest::status)
                .containsExactly(TeamRequestStatus.CANCELED);
        assertThat(world.records.skipsOf(review.id(), BEN)).isEmpty();
        assertThat(world.events.seen).containsExactly("manager " + review.id() + " " + BEN);
        assertThat(world.members.joinedBy(CREATOR)).isEmpty();
    }

    @Test
    void aManagerWhoIsNoLongerAParticipantFallsBackToTheEarliestParticipant() {
        Schedule review = created(CREATOR, meeting(TOMORROW));
        join(AMY, review);
        join(BEN, review);

        world.detach.detach(world.team, CREATOR, Map.of(review.id(), STRANGER));

        assertThat(world.schedules.findById(review.id()).orElseThrow().userId()).isEqualTo(AMY);
    }

    @Test
    void anUpcomingScheduleWithoutParticipantsIsDeletedOnLeaving() {
        Schedule lonely = created(CREATOR, meeting(TOMORROW));

        world.events.seen.clear();
        DetachedSchedules detached = world.detach.detach(world.team, CREATOR, Map.of());

        assertThat(detached.deleted()).containsExactly(lonely.id());
        assertThat(world.schedules.findById(lonely.id())).isEmpty();
        assertThat(world.events.seen).isEmpty();
    }

    @Test
    void pastSchedulesGoToTheEarliestParticipantOrAreDeleted() {
        Schedule shared = created(CREATOR, meeting(LAST_WEEK));
        world.members.join(shared.id(), BEN, ScheduleRole.EDITOR);
        world.members.join(shared.id(), AMY, ScheduleRole.EDITOR);
        Schedule alone = created(CREATOR, meeting(LAST_WEEK.plusDays(1)));

        DetachedSchedules detached = world.detach.detach(world.team, CREATOR, Map.of(shared.id(), AMY));

        assertThat(detached.handedOver()).containsExactly(Map.entry(shared.id(), BEN));
        assertThat(detached.deleted()).containsExactly(alone.id());
        assertThat(world.schedules.findById(shared.id()).orElseThrow().userId()).isEqualTo(BEN);
        assertThat(world.records.teamOf(shared.id()).orElseThrow().handedOverAt())
                .isEqualTo(NOW);
    }

    @Test
    void automaticHandoverGivesEveryScheduleToItsEarliestParticipant() {
        Schedule first = created(CREATOR, meeting(TOMORROW));
        join(BEN, first);
        join(AMY, first);
        Schedule second = created(CREATOR, meeting(TOMORROW.plusDays(2)));
        join(AMY, second);

        world.events.seen.clear();
        world.detach.detach(world.team, CREATOR, Map.of());

        assertThat(world.schedules.findById(first.id()).orElseThrow().userId()).isEqualTo(BEN);
        assertThat(world.schedules.findById(second.id()).orElseThrow().userId()).isEqualTo(AMY);
        assertThat(List.of(first, second)).allSatisfy(schedule -> assertThat(
                        world.records.teamOf(schedule.id()).orElseThrow().handedOverAt())
                .isEqualTo(NOW));
        assertThat(world.events.seen)
                .containsExactlyInAnyOrder("manager " + first.id() + " " + BEN, "manager " + second.id() + " " + AMY);
    }

    @Test
    void theHandedOverMarkReachesRowsBadgesAndRequestsOnlyForHandedOverSchedules() {
        Schedule review = created(CREATOR, meeting(TOMORROW));
        join(AMY, review);
        join(BEN, review);
        Schedule other = created(LEADER, meeting(TOMORROW));
        join(AMY, other);
        world.records.save(TeamScheduleRequest.pending(review.id(), AMY, TeamRequestKind.RECONFIRM, null, NOW));
        world.records.save(TeamScheduleRequest.pending(other.id(), AMY, TeamRequestKind.RECONFIRM, null, NOW));

        world.detach.detach(world.team, CREATOR, Map.of(review.id(), BEN));

        List<Schedule> both = List.of(
                world.schedules.findById(review.id()).orElseThrow(),
                world.schedules.findById(other.id()).orElseThrow());
        assertThat(world.list.rowsOf(AMY, both))
                .extracting(row -> row.schedule().id(), TeamScheduleRow::creatorName, TeamScheduleRow::handedOver)
                .containsExactly(tuple(review.id(), "서연", true), tuple(other.id(), "모임장", false));
        Map<UUID, TeamBadge> badges = new TeamScheduleBadges(world.records, world.teams).badgesOf(AMY, both);
        assertThat(badges.get(review.id()).handedOver()).isTrue();
        assertThat(badges.get(other.id()).handedOver()).isFalse();
        assertThat(world.requests.list(AMY))
                .extracting(item -> item.schedule().id(), MyTeamRequest::creatorName, MyTeamRequest::handedOver)
                .containsExactlyInAnyOrder(tuple(review.id(), "서연", true), tuple(other.id(), "모임장", false));
    }

    @Test
    void leavingRemovesEveryMemberRowClosesAnswersAndClearsSkips() {
        Schedule upcoming = created(LEADER, meeting(TOMORROW));
        join(AMY, upcoming);
        world.records.save(TeamScheduleRequest.pending(upcoming.id(), AMY, TeamRequestKind.RECONFIRM, null, NOW));
        world.records.skip(upcoming.id(), AMY, LocalDate.parse("2026-10-05"));
        Schedule past = created(LEADER, meeting(LAST_WEEK));
        world.members.join(past.id(), AMY, ScheduleRole.EDITOR);
        Schedule invited = world.create.create(
                BEN,
                world.team,
                new NewTeamSchedule(
                        meeting(TOMORROW), TeamCategoryType.PLAIN, TeamAudience.SELECTED, List.of(AMY), true));
        Schedule birthday = world.create.create(
                LEADER,
                world.team,
                new NewTeamSchedule(
                        meeting(TOMORROW), TeamCategoryType.ANNIVERSARY, TeamAudience.ALL, List.of(), null));
        world.deleteOrLeave.leave(AMY, birthday.id());
        world.events.seen.clear();

        DetachedSchedules detached = world.detach.detach(world.team, AMY, Map.of());

        assertThat(detached.left()).containsExactlyInAnyOrder(upcoming.id(), past.id(), invited.id(), birthday.id());
        assertThat(world.members.find(upcoming.id(), AMY)).isEmpty();
        assertThat(world.members.find(past.id(), AMY)).isEmpty();
        assertThat(world.requestsOf(AMY, upcoming))
                .extracting(TeamScheduleRequest::status)
                .containsOnly(TeamRequestStatus.CANCELED);
        assertThat(world.requestsOf(AMY, invited))
                .singleElement()
                .extracting(TeamScheduleRequest::status)
                .isEqualTo(TeamRequestStatus.CANCELED);
        assertThat(world.records.skipsOf(upcoming.id(), AMY)).isEmpty();
        assertThat(world.requestsOf(AMY, birthday))
                .as("the opt-out marker is forgotten")
                .isEmpty();
        assertThat(world.events.seen).isEmpty();
        assertThat(world.records.teamOf(upcoming.id()).orElseThrow().handedOver())
                .as("leaving someone else's schedule hands nothing over")
                .isFalse();
    }

    @Test
    void purgeDeletesEveryScheduleOfTheTeam() {
        Schedule future = created(CREATOR, meeting(TOMORROW));
        Schedule past = created(LEADER, meeting(LAST_WEEK));

        int purged = world.hiding.purge(world.team);

        assertThat(purged).isEqualTo(2);
        assertThat(world.schedules.findById(future.id())).isEmpty();
        assertThat(world.schedules.findById(past.id())).isEmpty();
        assertThat(world.records.ofTeam(world.team)).isEmpty();
    }

    private Schedule created(UUID creator, NewSchedule schedule) {
        return world.create.create(
                creator,
                world.team,
                new NewTeamSchedule(schedule, TeamCategoryType.PLAIN, TeamAudience.ALL, List.of(), null));
    }

    private void join(UUID userId, Schedule schedule) {
        world.answer.answer(userId, schedule.id(), TeamScheduleAnswer.JOIN);
    }

    private static NewSchedule recurring(OffsetDateTime startAt, OffsetDateTime until) {
        return new NewSchedule(
                "아침 회의",
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.DAILY,
                until);
    }
}
