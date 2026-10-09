package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.TOMORROW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.InvalidTeamScheduleException;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.TeamScheduleAfterEndException;

/** 모임 일정 만들기(설계 5절) — 요청 대상 고정, 신청 받기, 성격별 모양, 막는 경우. */
class CreateTeamScheduleTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();

    @Test
    void invitesEveryCurrentTeammateButTheCreatorWhenSentToTheWholeTeam() {
        Schedule created = world.plainToAll();

        ScheduleTeam team = world.records.teamOf(created.id()).orElseThrow();
        assertThat(team.audience()).isEqualTo(TeamAudience.ALL);
        assertThat(team.applyOpen()).isTrue();
        assertThat(team.ownerId()).isEqualTo(CREATOR);
        assertThat(team.categoryType()).isEqualTo(TeamCategoryType.PLAIN);
        assertThat(world.records.all(created.id()))
                .allMatch(request -> request.is(TeamRequestKind.INVITE, TeamRequestStatus.PENDING))
                .extracting(TeamScheduleRequest::userId)
                .containsExactlyInAnyOrder(LEADER, AMY, BEN);
        assertThat(world.placeOf(AMY, created)).isEqualTo(MyPlace.INVITED);
    }

    /** 참여자 편집은 기본이 꺼짐이다 — 만든 사람만 고친다. 켜서 만들면 켠 채로 적는다(2026-10-09). */
    @Test
    void createsWithParticipantsOnlyCheckingUnlessAsked() {
        Schedule byDefault = world.plainToAll();
        Schedule open = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(
                        TeamScheduleWorld.meeting(TeamScheduleWorld.TOMORROW),
                        TeamCategoryType.PLAIN,
                        TeamAudience.ALL,
                        List.of(),
                        null,
                        true));

        assertThat(world.records.teamOf(byDefault.id()).orElseThrow().participantsCanEdit())
                .isFalse();
        assertThat(world.records.teamOf(open.id()).orElseThrow().participantsCanEdit())
                .isTrue();
    }

    @Test
    void fixesTheInvitedPeopleAtCreationSoALaterTeammateCanOnlyApply() {
        Schedule created = world.plainToAll();
        UUID late = UUID.randomUUID();
        world.teams.join(world.team, late, TeamMemberRole.MEMBER);

        assertThat(world.requestsOf(late, created)).isEmpty();
        assertThat(world.placeOf(late, created)).isEqualTo(MyPlace.CAN_APPLY);
    }

    @Test
    void invitesOnlyTheChosenTeammatesAndKeepsTheApplySwitch() {
        Schedule closed = world.selected(false, AMY);
        Schedule byDefault = world.selected(null, AMY, BEN);

        assertThat(world.records.all(closed.id()))
                .extracting(TeamScheduleRequest::userId)
                .containsExactly(AMY);
        assertThat(world.records.teamOf(closed.id()).orElseThrow().applyOpen()).isFalse();
        assertThat(world.records.teamOf(byDefault.id()).orElseThrow().applyOpen())
                .isTrue();
        assertThatThrownBy(() -> world.placeOf(BEN, closed))
                .isInstanceOf(com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException.class);
    }

    @Test
    void dropsTheCategoryColorAndCalendarPairBecauseTheTeamColorIsTheColor() {
        Schedule created = world.plainToAll();

        assertThat(created.categoryId()).isNull();
        assertThat(created.color()).isNull();
        assertThat(created.userId()).isEqualTo(CREATOR);
        assertThat(created.title()).isEqualTo("디자인 리뷰");
    }

    @Test
    void refusesAChosenListThatIsEmptyHasTheCreatorOrSomeoneOutsideTheTeam() {
        assertThatThrownBy(() -> world.selected(true))
                .isInstanceOfSatisfying(InvalidTeamScheduleException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidTeamScheduleException.Reason.TARGETS_EMPTY));
        assertThatThrownBy(() -> world.selected(true, CREATOR))
                .isInstanceOfSatisfying(InvalidTeamScheduleException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidTeamScheduleException.Reason.TARGET_IS_CREATOR));
        assertThatThrownBy(() -> world.selected(true, AMY, STRANGER))
                .isInstanceOfSatisfying(InvalidTeamScheduleException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidTeamScheduleException.Reason.TARGET_NOT_A_MEMBER));
        assertThat(world.schedules.saved()).isEmpty();
    }

    @Test
    void refusesAMissingCategoryType() {
        NewTeamSchedule untyped =
                new NewTeamSchedule(TeamScheduleWorld.meeting(TOMORROW), null, TeamAudience.ALL, List.of(), null);

        assertThatThrownBy(() -> world.create.create(CREATOR, world.team, untyped))
                .isInstanceOfSatisfying(InvalidTeamScheduleException.class, e -> assertThat(e.reason())
                        .isEqualTo(InvalidTeamScheduleException.Reason.CATEGORY_TYPE_MISSING));
    }

    @Test
    void refusesSomeoneOutsideTheTeamAndAnEndedTeam() {
        assertThatThrownBy(() ->
                        world.create.create(STRANGER, world.team, TeamScheduleWorld.toAll(TeamCategoryType.PLAIN)))
                .isInstanceOfSatisfying(TeamUnavailableException.class, e -> assertThat(e.reason())
                        .isEqualTo(TeamUnavailableException.Reason.NOT_FOUND));

        world.teams.changeStatus(world.team, TeamLifecycle.ARCHIVED);

        assertThatThrownBy(() -> world.plainToAll())
                .isInstanceOfSatisfying(TeamUnavailableException.class, e -> assertThat(e.reason())
                        .isEqualTo(TeamUnavailableException.Reason.ENDED));
    }

    @Test
    void hidesATeamPendingDeletionFromMembersButTellsTheLeaderItEnded() {
        world.teams.changeStatus(world.team, TeamLifecycle.PENDING_DELETE);

        assertThatThrownBy(() -> world.plainToAll())
                .isInstanceOfSatisfying(TeamUnavailableException.class, e -> assertThat(e.reason())
                        .isEqualTo(TeamUnavailableException.Reason.NOT_FOUND));
        assertThatThrownBy(
                        () -> world.create.create(LEADER, world.team, TeamScheduleWorld.toAll(TeamCategoryType.PLAIN)))
                .isInstanceOfSatisfying(TeamUnavailableException.class, e -> assertThat(e.reason())
                        .isEqualTo(TeamUnavailableException.Reason.ENDED));
    }

    @Test
    void refusesAScheduleStartingAfterTheTeamEndsButTakesOneStartingExactlyThen() {
        world.teams.endsAt(world.team, TOMORROW.toInstant());
        NewTeamSchedule late = new NewTeamSchedule(
                TeamScheduleWorld.meeting(TOMORROW.plusSeconds(1)), TeamCategoryType.PLAIN, null, null, null);

        assertThatThrownBy(() -> world.create.create(CREATOR, world.team, late))
                .isInstanceOfSatisfying(TeamScheduleAfterEndException.class, e -> assertThat(e.teamEndsAt())
                        .isEqualTo(TOMORROW.toInstant()));
        assertThat(world.plainToAll()).isNotNull();
    }

    @Test
    void foldsAnItineraryIntoAWholeDayTripWithoutRecurrence() {
        NewSchedule weekly = new NewSchedule(
                "제주 워크숍",
                null,
                TOMORROW,
                TOMORROW.plusDays(2),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.WEEKLY,
                null);

        Schedule created = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(weekly, TeamCategoryType.ITINERARY, TeamAudience.ALL, List.of(), null));

        assertThat(created.allDay()).isTrue();
        assertThat(created.recurrence()).isEqualTo(ScheduleRecurrence.NONE);
        assertThat(world.records.teamOf(created.id()).orElseThrow().categoryType())
                .isEqualTo(TeamCategoryType.ITINERARY);
    }

    @Test
    void putsAnAnniversaryInEveryTeammatesCalendarWithoutInvites() {
        Schedule created = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(
                        TeamScheduleWorld.meeting(TOMORROW),
                        TeamCategoryType.ANNIVERSARY,
                        TeamAudience.SELECTED,
                        List.of(AMY),
                        false));

        ScheduleTeam team = world.records.teamOf(created.id()).orElseThrow();
        assertThat(team.audience()).isEqualTo(TeamAudience.ALL);
        assertThat(team.applyOpen()).isTrue();
        assertThat(team.acceptsApplications()).isFalse();
        assertThat(world.records.all(created.id())).isEmpty();
        assertThat(world.members.membersOf(created.id()))
                .allMatch(member -> member.role() == ScheduleRole.EDITOR)
                .extracting(member -> member.userId())
                .containsExactlyInAnyOrder(LEADER, AMY, BEN);
        assertThat(world.placeOf(AMY, created)).isEqualTo(MyPlace.PARTICIPANT);
    }

    @Test
    void createsInOneTransaction() throws NoSuchMethodException {
        assertThat(CreateTeamSchedule.class
                        .getMethod("create", UUID.class, UUID.class, NewTeamSchedule.class)
                        .isAnnotationPresent(Transactional.class))
                .isTrue();
    }

    @Test
    void acceptsATeamScheduleStartingInThePast() {
        OffsetDateTime yesterday = TOMORROW.minusDays(2);

        Schedule created = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(TeamScheduleWorld.meeting(yesterday), TeamCategoryType.TODO, null, null, null));

        assertThat(world.records.teamOf(created.id()).orElseThrow().categoryType())
                .isEqualTo(TeamCategoryType.TODO);
    }

    /**
     * 모임 연동에서 찾은 제안으로 만든 모임 일정은 출처를 남긴다 — AI가 찾았고, 어느 제안·어느 메신저 방인지. 나머지 규칙(요청 대상,
     * 성격)은 손으로 만든 것과 같다.
     */
    @Test
    void aTeamScheduleFromAProposalKeepsItsOrigin() {
        UUID proposalId = UUID.randomUUID();
        ScheduleOrigin origin = new ScheduleOrigin("slack", "C123", "general", "1700000000.0001");

        Schedule created = world.create.createFromProposal(
                CREATOR, world.team, TeamScheduleWorld.toAll(TeamCategoryType.TODO), proposalId, origin);

        assertThat(created.source()).isEqualTo(ScheduleSource.AI);
        assertThat(created.interpretationId()).isEqualTo(proposalId);
        assertThat(created.origin()).isEqualTo(origin);
        assertThat(world.records.teamOf(created.id()).orElseThrow().categoryType())
                .isEqualTo(TeamCategoryType.TODO);
        assertThat(world.records.all(created.id()))
                .extracting(TeamScheduleRequest::userId)
                .containsExactlyInAnyOrder(LEADER, AMY, BEN);
    }
}
