package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.NOW;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.TOMORROW;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.occurrence.SplitScheduleSeries;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.expiry.ExpireTeamScheduleRequests;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamChangeEffect;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChange;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChangeNotices;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamReconfirm;
import com.jaeychoi.omnime.domain.schedule.team.respond.ReconfirmAnswered;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleReconfirmNotPendingException;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 다시 묻기(설계 7절) — 성격마다 무엇이 바뀌면 묻는지, 고치기 길마다 창구가 불리는지, 기다리는 줄의 만들기·새로 하기·계열이 회차를 덮기,
 * 답하기(참여·계열 거절은 빠지기·회차 거절은 회차 빠짐), 빠진 회차가 그 사람에게만 취소로 보이는지, 계열 나누기가 모임 기록을 옮기는지,
 * 정기 작업이 지난 응답을 닫는지.
 */
class TeamScheduleReconfirmTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final LocalDate FIRST = LocalDate.parse("2026-10-05");
    private static final LocalDate SECOND = LocalDate.parse("2026-10-12");
    private static final LocalDate THIRD = LocalDate.parse("2026-10-19");

    private final TeamScheduleWorld world = new TeamScheduleWorld();
    private final List<TeamScheduleChangeNotices.Notice> notices = new ArrayList<>();
    private final MovingClock clock = new MovingClock(NOW);
    private final TeamScheduleChanges changes =
            new TeamScheduleChanges(world.records, world.members, notices::add, clock);
    private final InMemoryScheduleOccurrenceOverrides overrides =
            new InMemoryScheduleOccurrenceOverrides(world.schedules);
    private final UpdateSharedSchedule updates = new UpdateSharedSchedule(
            world.access,
            world.schedules,
            new UpdateSchedule(world.schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            world.members,
            clock,
            changes);
    private final EditSharedSchedule edits =
            new EditSharedSchedule(world.access, world.members, clock, world.records, changes);
    private final ReviseOccurrence revise = new ReviseOccurrence(overrides);
    private final CancelOccurrence cancel = new CancelOccurrence(overrides);
    private final SplitScheduleSeries split = new SplitScheduleSeries(
            world.schedules,
            overrides,
            new InMemoryScheduleSeriesSplits(world.schedules, overrides, new InMemoryScheduleCompletions(), SEOUL),
            InMemoryScheduleCategoryOwnership.allowingAll(),
            (userId, categoryId) -> false);
    private final AnswerTeamReconfirm reconfirm = new AnswerTeamReconfirm(
            world.access,
            world.links,
            world.records,
            world.teams,
            world.deleteOrLeave,
            AfterSomeoneLeft.nothing(),
            clock);

    @Test
    void decidesTheEffectByTheScheduleType() {
        TeamScheduleChange time = new TeamScheduleChange(true, false, false, false, false, false);
        TeamScheduleChange day = new TeamScheduleChange(true, false, true, true, false, false);
        TeamScheduleChange endDay = new TeamScheduleChange(true, false, false, true, false, false);
        TeamScheduleChange rule = new TeamScheduleChange(false, false, false, false, true, false);
        TeamScheduleChange allDay = new TeamScheduleChange(false, true, false, false, false, false);
        TeamScheduleChange place = new TeamScheduleChange(false, false, false, false, false, true);
        TeamScheduleChange nothing = TeamScheduleChange.none();

        assertThat(effects(TeamCategoryType.PLAIN, time, day, endDay, rule, allDay, place, nothing))
                .containsExactly(
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NONE);
        assertThat(effects(TeamCategoryType.ITINERARY, time, day, endDay, rule, allDay, place, nothing))
                .containsExactly(
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NONE);
        assertThat(effects(TeamCategoryType.TODO, time, day, endDay, rule, allDay, place, nothing))
                .containsExactly(
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NONE);
        assertThat(effects(TeamCategoryType.CHALLENGE, time, day, endDay, rule, allDay, place, nothing))
                .containsExactly(
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.RECONFIRM,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NONE);
        assertThat(effects(TeamCategoryType.ANNIVERSARY, time, day, endDay, rule, allDay, place, nothing))
                .containsExactly(
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NOTIFY_ONLY,
                        TeamChangeEffect.NONE);
    }

    @Test
    void readsWhatChangedBetweenTwoVersionsOfASeries() {
        Schedule before = weeklyPlain();
        Schedule laterSameDay = before.applying(moved(TOMORROW.plusHours(5)));
        Schedule nextDay = before.applying(moved(TOMORROW.plusDays(1)));
        Schedule retitled = before.applying(titled("새 이름"));

        assertThat(TeamScheduleChange.ofSeries(before, laterSameDay))
                .isEqualTo(new TeamScheduleChange(true, false, false, false, false, false));
        assertThat(TeamScheduleChange.ofSeries(before, nextDay).startDayChanged())
                .isTrue();
        assertThat(TeamScheduleChange.ofSeries(before, before.applying(weekdays(List.of(1, 3))))
                        .daysChanged())
                .isTrue();
        assertThat(TeamScheduleChange.ofSeries(before, retitled)).isEqualTo(TeamScheduleChange.none());
    }

    @Test
    void theOwnersTimeChangeAsksEveryParticipantButTheOwner() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);

        updates.update(CREATOR, weekly.id(), moved(TOMORROW.plusHours(5)));

        assertThat(world.records.requestsOf(weekly.id(), CREATOR)).isEmpty();
        assertThat(pendingReconfirms(weekly, AMY))
                .singleElement()
                .satisfies(request -> assertThat(request.coversSeries()).isTrue());
        assertThat(pendingReconfirms(weekly, BEN)).hasSize(1);
        assertThat(world.members.find(weekly.id(), AMY)).as("membership stays").isPresent();
        assertThat(Reconfirm.of(world.records.requestsOf(weekly.id(), AMY)).series())
                .isTrue();
        assertThat(notices).singleElement().satisfies(notice -> {
            assertThat(notice.effect()).isEqualTo(TeamChangeEffect.RECONFIRM);
            assertThat(notice.editorId()).isEqualTo(CREATOR);
            assertThat(notice.reconfirmed()).containsExactlyInAnyOrder(AMY, BEN);
        });
    }

    @Test
    void aParticipantsTimeChangeAsksTheOthersButNotTheEditor() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);

        updates.update(AMY, weekly.id(), moved(TOMORROW.plusHours(5)));

        assertThat(pendingReconfirms(weekly, AMY)).isEmpty();
        assertThat(pendingReconfirms(weekly, BEN)).hasSize(1);
        assertThat(world.records.requestsOf(weekly.id(), CREATOR)).isEmpty();
    }

    @Test
    void changingAgainBeforeAnAnswerRefreshesTheSamePendingRow() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        updates.update(CREATOR, weekly.id(), moved(TOMORROW.plusHours(5)));
        TeamScheduleRequest first = pendingReconfirms(weekly, AMY).getFirst();

        clock.set(NOW.plus(Duration.ofHours(1)));
        updates.update(CREATOR, weekly.id(), moved(TOMORROW.plusHours(6)));

        assertThat(pendingReconfirms(weekly, AMY)).singleElement().satisfies(request -> {
            assertThat(request.id()).isEqualTo(first.id());
            assertThat(request.createdAt()).isEqualTo(NOW.plus(Duration.ofHours(1)));
        });
    }

    @Test
    void aSeriesQuestionCoversPendingOccurrenceQuestions() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        reviseOccurrence(CREATOR, weekly, SECOND, TOMORROW.plusDays(7).plusHours(3));
        assertThat(pendingReconfirms(weekly, AMY))
                .singleElement()
                .satisfies(request -> assertThat(request.occurrenceDate()).isEqualTo(SECOND));

        updates.update(CREATOR, weekly.id(), moved(TOMORROW.plusHours(5)));

        assertThat(pendingReconfirms(weekly, AMY))
                .singleElement()
                .satisfies(request -> assertThat(request.coversSeries()).isTrue());
        assertThat(world.records.requestsOf(weekly.id(), AMY))
                .filteredOn(request -> SECOND.equals(request.occurrenceDate()))
                .singleElement()
                .satisfies(request -> assertThat(request.status()).isEqualTo(TeamRequestStatus.CANCELED));
    }

    @Test
    void anOccurrenceChangeAsksOnlyAboutThatOccurrenceAndSkipsWhoAlreadySkippedIt() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        world.records.skip(weekly.id(), BEN, SECOND);

        reviseOccurrence(AMY, weekly, SECOND, TOMORROW.plusDays(7).plusHours(3));

        assertThat(pendingReconfirms(weekly, AMY)).isEmpty();
        assertThat(pendingReconfirms(weekly, BEN)).isEmpty();
        assertThat(world.records.requestsOf(weekly.id(), CREATOR)).isEmpty();

        reviseOccurrence(CREATOR, weekly, THIRD, TOMORROW.plusDays(14).plusHours(3));
        assertThat(pendingReconfirms(weekly, AMY))
                .singleElement()
                .satisfies(request -> assertThat(request.occurrenceDate()).isEqualTo(THIRD));
        assertThat(pendingReconfirms(weekly, BEN)).hasSize(1);
    }

    @Test
    void cancellingAnOccurrenceClosesItsPendingQuestions() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        reviseOccurrence(CREATOR, weekly, SECOND, TOMORROW.plusDays(7).plusHours(3));

        edits.editOccurrence(
                CREATOR, weekly.id(), SECOND, SEOUL, ownerId -> cancel.cancel(ownerId, weekly.id(), SECOND, SEOUL));

        assertThat(pendingReconfirms(weekly, AMY)).isEmpty();
        assertThat(world.records.requestsOf(weekly.id(), AMY))
                .filteredOn(request -> request.kind() == TeamRequestKind.RECONFIRM)
                .singleElement()
                .satisfies(request -> assertThat(request.status()).isEqualTo(TeamRequestStatus.CANCELED));
    }

    @Test
    void placeAndTitleChangesDoNotAsk() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);

        updates.update(CREATOR, weekly.id(), located("회의실 B"));
        updates.update(CREATOR, weekly.id(), titled("새 이름"));

        assertThat(pendingReconfirms(weekly, AMY)).isEmpty();
        assertThat(notices).singleElement().satisfies(notice -> {
            assertThat(notice.effect()).isEqualTo(TeamChangeEffect.NOTIFY_ONLY);
            assertThat(notice.change().locationChanged()).isTrue();
            assertThat(notice.reconfirmed()).isEmpty();
        });
    }

    @Test
    void aTodoDeadlineChangeOnlyNotifies() {
        Schedule todo = joinedWeekly(TeamCategoryType.TODO);

        updates.update(CREATOR, todo.id(), moved(TOMORROW.plusDays(2)));

        assertThat(pendingReconfirms(todo, AMY)).isEmpty();
        assertThat(notices).singleElement().satisfies(notice -> assertThat(notice.effect())
                .isEqualTo(TeamChangeEffect.NOTIFY_ONLY));
    }

    @Test
    void aChallengeAsksOnlyWhenItsDaysChange() {
        Schedule challenge = joinedWeekly(TeamCategoryType.CHALLENGE);

        updates.update(CREATOR, challenge.id(), moved(TOMORROW.plusHours(2)));
        assertThat(pendingReconfirms(challenge, AMY)).as("time only").isEmpty();

        updates.update(CREATOR, challenge.id(), weekdays(List.of(1, 3)));
        assertThat(pendingReconfirms(challenge, AMY)).as("weekdays changed").hasSize(1);
    }

    @Test
    void anAnniversaryNeverAsks() {
        Schedule anniversary = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(
                        TeamScheduleWorld.meeting(TOMORROW), TeamCategoryType.ANNIVERSARY, null, null, null));

        updates.update(CREATOR, anniversary.id(), moved(TOMORROW.plusDays(3)));

        assertThat(pendingReconfirms(anniversary, AMY)).isEmpty();
        assertThat(notices).singleElement().satisfies(notice -> assertThat(notice.effect())
                .isEqualTo(TeamChangeEffect.NOTIFY_ONLY));
    }

    @Test
    void joiningAnswersTheQuestionAndKeepsTheParticipant() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        updates.update(CREATOR, weekly.id(), moved(TOMORROW.plusHours(5)));

        ReconfirmAnswered answered = reconfirm.answer(AMY, weekly.id(), null, TeamScheduleAnswer.JOIN);

        assertThat(answered.place()).contains(MyPlace.PARTICIPANT);
        assertThat(answered.reconfirm().isEmpty()).isTrue();
        assertThat(world.records.requestsOf(weekly.id(), AMY))
                .filteredOn(request -> request.kind() == TeamRequestKind.RECONFIRM)
                .singleElement()
                .satisfies(request -> {
                    assertThat(request.status()).isEqualTo(TeamRequestStatus.ACCEPTED);
                    assertThat(request.decidedBy()).isEqualTo(AMY);
                });
        assertThatThrownBy(() -> reconfirm.answer(AMY, weekly.id(), null, TeamScheduleAnswer.JOIN))
                .isInstanceOf(TeamScheduleReconfirmNotPendingException.class);
        assertThatThrownBy(() -> reconfirm.answer(CREATOR, weekly.id(), null, TeamScheduleAnswer.JOIN))
                .as("the owner is never asked")
                .isInstanceOf(TeamScheduleReconfirmNotPendingException.class);
    }

    @Test
    void decliningTheSeriesLeavesTheSchedule() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        reviseOccurrence(CREATOR, weekly, SECOND, TOMORROW.plusDays(7).plusHours(3));
        world.records.save(TeamScheduleRequest.pending(weekly.id(), AMY, TeamRequestKind.RECONFIRM, null, NOW));

        ReconfirmAnswered answered = reconfirm.answer(AMY, weekly.id(), null, TeamScheduleAnswer.DECLINE);

        assertThat(answered.place()).contains(MyPlace.CAN_APPLY);
        assertThat(world.members.find(weekly.id(), AMY)).isEmpty();
        assertThat(world.records.requestsOf(weekly.id(), AMY))
                .extracting(TeamScheduleRequest::kind, TeamScheduleRequest::occurrenceDate, TeamScheduleRequest::status)
                .containsExactlyInAnyOrder(
                        tuple(TeamRequestKind.INVITE, null, TeamRequestStatus.CANCELED),
                        tuple(TeamRequestKind.RECONFIRM, SECOND, TeamRequestStatus.CANCELED),
                        tuple(TeamRequestKind.RECONFIRM, null, TeamRequestStatus.DECLINED));
    }

    @Test
    void decliningAnOccurrenceSkipsOnlyThatOccurrenceForThatPerson() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        reviseOccurrence(CREATOR, weekly, SECOND, TOMORROW.plusDays(7).plusHours(3));

        ReconfirmAnswered answered = reconfirm.answer(AMY, weekly.id(), SECOND, TeamScheduleAnswer.DECLINE);

        assertThat(answered.place()).contains(MyPlace.PARTICIPANT);
        assertThat(world.members.find(weekly.id(), AMY)).isPresent();
        assertThat(world.records.skipsOf(weekly.id(), AMY)).containsExactly(SECOND);
        assertThat(world.records.requestsOf(weekly.id(), AMY))
                .filteredOn(request -> request.kind() == TeamRequestKind.RECONFIRM)
                .singleElement()
                .satisfies(request -> assertThat(request.status()).isEqualTo(TeamRequestStatus.DECLINED));
        assertThatThrownBy(() -> reconfirm.answer(BEN, weekly.id(), THIRD, TeamScheduleAnswer.DECLINE))
                .isInstanceOf(TeamScheduleReconfirmNotPendingException.class);
    }

    @Test
    void aSkippedOccurrenceLooksCancelledOnlyToThePersonWhoSkippedIt() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        world.records.skip(weekly.id(), AMY, SECOND);
        ListScheduleOccurrences occurrences =
                new ListScheduleOccurrences(world.schedules, overrides, 92, world.records);

        OccurrenceOverrides forAmy =
                occurrences.overridesOf(AMY, List.of(weekly)).get(weekly.id());
        OccurrenceOverrides forBen =
                occurrences.overridesOf(BEN, List.of(weekly)).getOrDefault(weekly.id(), OccurrenceOverrides.none());

        assertThat(forAmy.on(SECOND))
                .hasValueSatisfying(override -> assertThat(override.cancelled()).isTrue());
        assertThat(forBen.isEmpty()).isTrue();
    }

    @Test
    void splittingASeriesCarriesTheTeamRecordsToTheTail() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        world.records.save(TeamScheduleRequest.pending(weekly.id(), BEN, TeamRequestKind.RECONFIRM, FIRST, NOW));
        world.records.save(TeamScheduleRequest.pending(weekly.id(), BEN, TeamRequestKind.RECONFIRM, THIRD, NOW));
        world.records.save(TeamScheduleRequest.pending(weekly.id(), AMY, TeamRequestKind.RECONFIRM, null, NOW));
        world.records.skip(weekly.id(), AMY, FIRST);
        world.records.skip(weekly.id(), AMY, THIRD);

        ScheduleSeriesSplits.Split result = edits.splitSeries(
                CREATOR,
                weekly.id(),
                titled("후반 회의"),
                (ownerId, update) -> split.split(ownerId, weekly.id(), SECOND, update, SEOUL));
        UUID tail = result.next().id();

        assertThat(tail).isNotEqualTo(weekly.id());
        assertThat(world.records.teamOf(tail)).hasValueSatisfying(team -> {
            assertThat(team.teamId()).isEqualTo(world.team);
            assertThat(team.audience()).isEqualTo(TeamAudience.ALL);
            assertThat(team.categoryType()).isEqualTo(TeamCategoryType.PLAIN);
        });
        assertThat(world.records.requestsOf(tail, AMY))
                .filteredOn(request -> request.kind() == TeamRequestKind.INVITE)
                .singleElement()
                .satisfies(invite -> {
                    assertThat(invite.kind()).isEqualTo(TeamRequestKind.INVITE);
                    assertThat(invite.status()).isEqualTo(TeamRequestStatus.ACCEPTED);
                });
        assertThat(pendingReconfirms(
                        world.schedules.findByIdAndUserId(tail, CREATOR).orElseThrow(), BEN))
                .extracting(TeamScheduleRequest::occurrenceDate)
                .containsExactly(THIRD);
        assertThat(pendingReconfirms(weekly, BEN))
                .extracting(TeamScheduleRequest::occurrenceDate)
                .containsExactly(FIRST);
        assertThat(pendingReconfirms(
                        world.schedules.findByIdAndUserId(tail, CREATOR).orElseThrow(), AMY))
                .as("a pending series question is owed for both parts")
                .singleElement()
                .satisfies(request -> assertThat(request.coversSeries()).isTrue());
        assertThat(pendingReconfirms(weekly, AMY))
                .singleElement()
                .satisfies(request -> assertThat(request.coversSeries()).isTrue());
        assertThat(world.records.skipsOf(tail, AMY)).containsExactly(THIRD);
        assertThat(world.records.skipsOf(weekly.id(), AMY)).containsExactly(FIRST);
        assertThat(world.members.find(tail, AMY)).isPresent();
        assertThat(notices).as("a title change asks nobody").isEmpty();
    }

    @Test
    void movingTheTailOfASplitSeriesAsksAboutTheTail() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);

        ScheduleSeriesSplits.Split result = edits.splitSeries(
                CREATOR,
                weekly.id(),
                moved(TOMORROW.plusDays(7).plusHours(4)),
                (ownerId, update) -> split.split(ownerId, weekly.id(), SECOND, update, SEOUL));

        Schedule tail = result.next();
        assertThat(pendingReconfirms(tail, AMY)).singleElement().satisfies(request -> assertThat(request.coversSeries())
                .isTrue());
        assertThat(pendingReconfirms(weekly, AMY)).isEmpty();
    }

    @Test
    void theWorkerClosesRequestsWhoseTimeHasPassed() {
        Schedule weekly = joinedWeekly(TeamCategoryType.PLAIN);
        Schedule invited = world.selected(true, BEN);
        world.apply.apply(AMY, invited.id());
        world.records.save(TeamScheduleRequest.pending(weekly.id(), AMY, TeamRequestKind.RECONFIRM, null, NOW));
        world.records.save(TeamScheduleRequest.pending(weekly.id(), BEN, TeamRequestKind.RECONFIRM, THIRD, NOW));

        Clock duringFirst = Clock.fixed(TOMORROW.plusMinutes(30).toInstant(), ZoneOffset.UTC);
        int closed =
                new ExpireTeamScheduleRequests(world.records, world.schedules, overrides, duringFirst).expireDue(1);

        assertThat(closed)
                .as("the leader's and Ben's invites, Amy's series question")
                .isEqualTo(3);
        assertThat(statusOf(weekly, TeamScheduleWorld.LEADER, TeamRequestKind.INVITE))
                .isEqualTo(TeamRequestStatus.EXPIRED);
        assertThat(statusOf(invited, BEN, TeamRequestKind.INVITE)).isEqualTo(TeamRequestStatus.EXPIRED);
        assertThat(statusOf(invited, AMY, TeamRequestKind.APPLY))
                .as("the one-off schedule is still going")
                .isEqualTo(TeamRequestStatus.PENDING);
        assertThat(statusOf(weekly, AMY, TeamRequestKind.RECONFIRM)).isEqualTo(TeamRequestStatus.EXPIRED);
        assertThat(statusOf(weekly, BEN, TeamRequestKind.RECONFIRM))
                .as("its occurrence is still ahead")
                .isEqualTo(TeamRequestStatus.PENDING);
        assertThat(world.members.find(weekly.id(), AMY))
                .as("an expired question keeps the participant")
                .isPresent();

        Clock afterThird = Clock.fixed(TOMORROW.plusDays(14).plusHours(2).toInstant(), ZoneOffset.UTC);
        new ExpireTeamScheduleRequests(world.records, world.schedules, overrides, afterThird).expireDue(100);

        assertThat(statusOf(weekly, BEN, TeamRequestKind.RECONFIRM)).isEqualTo(TeamRequestStatus.EXPIRED);
        assertThat(statusOf(invited, AMY, TeamRequestKind.APPLY)).isEqualTo(TeamRequestStatus.EXPIRED);
    }

    @Test
    void theWorkerUsesTheFirstOccurrenceEvenWhenItWasMovedEarlier() {
        Schedule weekly = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(weeklyMeeting(), TeamCategoryType.PLAIN, TeamAudience.ALL, List.of(), null));
        OffsetDateTime earlier = TOMORROW.minusHours(22);
        overrides.given(weekly.id(), OccurrenceOverride.of(FIRST, earlier, earlier.plusHours(1), false, null, null));

        Instant now = earlier.plusMinutes(10).toInstant();
        List<String> asked = new ArrayList<>();
        TeamScheduleRecords recording = (TeamScheduleRecords) Proxy.newProxyInstance(
                TeamScheduleRecords.class.getClassLoader(),
                new Class<?>[] {TeamScheduleRecords.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("pendingStartedBy")) {
                        asked.add(args[0] + "@" + args[1]);
                    }
                    try {
                        return method.invoke(world.records, args);
                    } catch (InvocationTargetException failure) {
                        throw failure.getCause();
                    }
                });

        new ExpireTeamScheduleRequests(recording, world.schedules, overrides, Clock.fixed(now, ZoneOffset.UTC))
                .expireDue(100);

        assertThat(statusOf(weekly, AMY, TeamRequestKind.INVITE)).isEqualTo(TeamRequestStatus.EXPIRED);
        assertThat(asked)
                .as("candidates reach as far ahead as an occurrence can be moved earlier, except applications")
                .containsExactly(
                        "INVITE@" + now.plus(Duration.ofDays(366)),
                        "APPLY@" + now,
                        "RECONFIRM@" + now.plus(Duration.ofDays(366)));
    }

    private static List<TeamChangeEffect> effects(TeamCategoryType type, TeamScheduleChange... changes) {
        List<TeamChangeEffect> found = new ArrayList<>();
        for (TeamScheduleChange change : changes) {
            found.add(TeamChangeEffect.decide(type, change));
        }
        return found;
    }

    /** 매주 월 10시, 멤버 모두에게. AMY·BEN이 참여한다. */
    /** 참여자도 고칠 수 있는 매주 일정 — 참여자가 고쳤을 때의 다시 묻기를 본다. */
    private Schedule joinedWeekly(TeamCategoryType type) {
        Schedule weekly = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(weeklyMeeting(), type, TeamAudience.ALL, List.of(), null, true));
        world.answer.answer(AMY, weekly.id(), TeamScheduleAnswer.JOIN);
        world.answer.answer(BEN, weekly.id(), TeamScheduleAnswer.JOIN);
        return weekly;
    }

    private static Schedule weeklyPlain() {
        return Schedule.create(CREATOR, weeklyMeeting());
    }

    private static NewSchedule weeklyMeeting() {
        return new NewSchedule(
                "주간 회의",
                null,
                TOMORROW,
                TOMORROW.plusHours(1),
                false,
                "Asia/Seoul",
                "회의실 A",
                null,
                null,
                List.of(),
                ScheduleRecurrence.WEEKLY,
                null);
    }

    private void reviseOccurrence(UUID editor, Schedule weekly, LocalDate date, OffsetDateTime startAt) {
        ReviseOccurrence.Change change = new ReviseOccurrence.Change(startAt, startAt.plusHours(1), null, null, null);
        edits.editOccurrence(
                editor, weekly.id(), date, SEOUL, ownerId -> revise.write(ownerId, weekly.id(), date, change, SEOUL));
    }

    private List<TeamScheduleRequest> pendingReconfirms(Schedule schedule, UUID userId) {
        return world.records.requestsOf(schedule.id(), userId).stream()
                .filter(request -> request.is(TeamRequestKind.RECONFIRM, TeamRequestStatus.PENDING))
                .toList();
    }

    private TeamRequestStatus statusOf(Schedule schedule, UUID userId, TeamRequestKind kind) {
        return world.records.requestsOf(schedule.id(), userId).stream()
                .filter(request -> request.kind() == kind)
                .reduce((first, second) -> second)
                .map(TeamScheduleRequest::status)
                .orElseThrow();
    }

    private static ScheduleUpdate moved(OffsetDateTime startAt) {
        return new ScheduleUpdate(null, null, startAt, startAt.plusHours(1), null, null, null, null, null);
    }

    private static ScheduleUpdate titled(String title) {
        return new ScheduleUpdate(title, null, null, null, null, null, null, null, null);
    }

    private static ScheduleUpdate located(String location) {
        return new ScheduleUpdate(null, null, null, null, null, null, location, null, null);
    }

    private static ScheduleUpdate weekdays(List<Integer> days) {
        return new ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                ScheduleRecurrence.WEEKLY,
                days,
                null,
                null,
                null,
                false,
                null,
                false);
    }

    /** 시험이 옮기는 시계. */
    private static final class MovingClock extends Clock {

        private Instant now;

        private MovingClock(Instant now) {
            this.now = now;
        }

        void set(Instant to) {
            now = to;
        }

        @Override
        public ZoneId getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return now;
        }
    }
}
