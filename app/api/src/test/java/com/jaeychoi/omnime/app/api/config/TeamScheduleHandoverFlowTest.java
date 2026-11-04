package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.MyPlace;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.handover.DetachFromTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.FindUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.HideTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.InMemoryTeamScheduleOwners;
import com.jaeychoi.omnime.domain.schedule.team.list.CountOpenUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.GlanceMyTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamInvite;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.InMemoryTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdjustTimePollsToTeam;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.team.EndPolicy;
import com.jaeychoi.omnime.domain.team.InMemoryTeams;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.RecordingTeamEvents;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamAllowances;
import com.jaeychoi.omnime.domain.team.TeamDraft;
import com.jaeychoi.omnime.domain.team.TeamFixtures;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.integration.TeamIntegrations;
import com.jaeychoi.omnime.domain.team.invite.InMemoryInviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;
import com.jaeychoi.omnime.domain.team.manage.DeleteTeam;
import com.jaeychoi.omnime.domain.team.manage.EditTeam;
import com.jaeychoi.omnime.domain.team.manage.KickTeamMember;
import com.jaeychoi.omnime.domain.team.manage.LeaveTeam;
import com.jaeychoi.omnime.domain.team.manage.RestoreTeam;
import com.jaeychoi.omnime.domain.team.manage.TeamEndsBeforeSchedulesException;
import com.jaeychoi.omnime.domain.team.manage.TeamHasUpcomingSchedulesException;
import com.jaeychoi.omnime.domain.team.manage.TeamManagerRequiredException;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.support.common.AfterCommit;

/**
 * 모임 쪽 유스케이스(나가기·내보내기·삭제·끝나는 날 바꾸기·되살리기·완전 삭제)가 일정 쪽 창구 구현을 지나 모임 일정에 닿는 흐름 —
 * 모임 만들기 → 일정 → 멤버이 답함 → 만든 사람이 관리자를 골라 나감 → 새 관리자가 주인으로 자기 캘린더에서 본다.
 */
class TeamScheduleHandoverFlowTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final OffsetDateTime TOMORROW = OffsetDateTime.parse("2026-10-05T14:00:00+09:00");
    private static final OffsetDateTime LAST_WEEK = OffsetDateTime.parse("2026-09-27T14:00:00+09:00");

    /** 근무표가 없는 모임 — 떠나는 사람을 뺄 근무표가 없다. */
    private static final EditRosterMembers NO_ROSTERS = new EditRosterMembers(
            new InMemoryRosters(),
            new RosterGate(new InMemoryRosters(), new FixedRosterTeams()),
            new com.jaeychoi.omnime.domain.roster.InMemoryRosterTemplates(),
            new RosterLimits(20, 1240, 62),
            RosterCalendar.NONE,
            RosterEvents.NONE,
            new com.jaeychoi.omnime.domain.roster.swap.CloseStaleRosterSwaps(
                    new com.jaeychoi.omnime.domain.roster.swap.InMemoryRosterSwaps(new InMemoryRosters()),
                    com.jaeychoi.omnime.domain.roster.swap.RosterSwapEvents.NONE),
            java.time.Clock.systemUTC());

    private final User leader = User.create("재용", SEOUL);
    private final User minji = User.create("민지", SEOUL);
    private final User hyunwoo = User.create("현우", SEOUL);
    private final User seoyeon = User.create("서연", SEOUL);

    private final Ticking clock = new Ticking(NOW);
    private final List<String> pushed = new ArrayList<>();
    private final AfterCommit afterCommit = Runnable::run;

    private final InMemoryTeams teamStore = new InMemoryTeams();
    private final StoredTeamDirectory directory = new StoredTeamDirectory(teamStore);
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, directory);
    private final SchedulesWithJoined calendar =
            new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"), records);
    private final TeamSchedulePushes pushes = new TeamSchedulePushes(
            sender(),
            members,
            schedules,
            overrides,
            records,
            directory,
            InMemoryUsers.with(leader, minji, hyunwoo, seoyeon),
            afterCommit);

    private final InMemoryTimePolls timePolls = new InMemoryTimePolls();
    private final IncludeInTeamAnniversaries anniversaries = new IncludeInTeamAnniversaries(records, links, clock);
    private final TeamSchedules side = new ScheduleSideTeamSchedules(
            new FindUpcomingTeamSchedules(records, schedules, overrides, members, clock),
            new DetachFromTeamSchedules(
                    records,
                    schedules,
                    overrides,
                    members,
                    links,
                    new InMemoryTeamScheduleOwners(schedules, members, records),
                    anniversaries,
                    AfterSomeoneLeft.nothing(),
                    pushes,
                    clock),
            new HideTeamSchedules(records),
            anniversaries,
            new GlanceMyTeamSchedules(
                    records, schedules, new ListScheduleOccurrences(schedules, overrides, 92, records), 92, clock),
            new CountOpenUpcomingTeamSchedules(new InMemoryTeamScheduleQueries(schedules, members, records), clock),
            new AdjustTimePollsToTeam(timePolls, TeamTimePollEvents.NONE, clock),
            NO_ROSTERS);

    private final TeamAllowances allowances = userId -> new TeamAllowance(5, 10);
    private final RecordingTeamEvents teamEvents = new RecordingTeamEvents();
    private final JoinTeam joinTeam = new JoinTeam(
            teamStore, allowances, TeamFixtures.DIGEST, new InMemoryInviteCodeAttempts(10), teamEvents, side, clock);
    private final LeaveTeam leaveTeam = new LeaveTeam(teamStore, side, teamEvents, clock);
    private final KickTeamMember kick = new KickTeamMember(teamStore, side, teamEvents, clock);
    private final DeleteTeam deleteTeam = new DeleteTeam(teamStore, side, teamEvents, clock);
    private final EditTeam editTeam = new EditTeam(teamStore, allowances, side, teamEvents, clock);
    private final RestoreTeam restoreTeam =
            new RestoreTeam(teamStore, allowances, side, teamEvents, TeamIntegrations.NONE, clock);
    private final AdvanceTeamLifecycle lifecycle =
            new AdvanceTeamLifecycle(teamStore, side, teamEvents, TeamIntegrations.NONE, Duration.ofDays(3), clock);

    private final CreateTeamSchedule createSchedule =
            new CreateTeamSchedule(schedules, directory, records, links, pushes, clock);
    private final AnswerTeamInvite answer = new AnswerTeamInvite(access, links, records, directory, pushes, clock);
    private final DeleteOrLeaveSchedule deleteOrLeave = new DeleteOrLeaveSchedule(
            access, new DeleteSchedule(schedules), members, AfterSomeoneLeft.nothing(), records, pushes, clock);

    private final UUID team;

    TeamScheduleHandoverFlowTest() {
        members.teamRecords = records;
        members.clock = clock;
        records.memberships =
                (scheduleId, userId) -> members.find(scheduleId, userId).isPresent();
        records.scheduleDeleter =
                id -> schedules.deleteById(id, ScheduleDeletion.by(null, ScheduleDeletedVia.TEAM_DELETED));
        members.nicknames.put(minji.id(), "민지");
        members.nicknames.put(hyunwoo.id(), "현우");
        members.nicknames.put(seoyeon.id(), "서연");
        team = new com.jaeychoi.omnime.domain.team.manage.CreateTeam(teamStore, allowances, TeamFixtures.DIGEST, clock)
                .create(leader.id(), TeamFixtures.draft("Omnime 프로젝트팀", JoinPolicy.AUTO))
                .team()
                .id();
        List.of(minji, hyunwoo, seoyeon).forEach(user -> join(user.id()));
    }

    @Test
    void theCreatorLeavesPickingAManagerWhoThenOwnsTheScheduleInTheirCalendar() {
        Schedule review = createdBy(minji.id(), meeting("디자인 리뷰", TOMORROW));
        answer.answer(hyunwoo.id(), review.id(), TeamScheduleAnswer.JOIN);
        answer.answer(seoyeon.id(), review.id(), TeamScheduleAnswer.JOIN);
        pushed.clear();

        assertThatThrownBy(() -> leaveTeam.leave(minji.id(), team, Map.of()))
                .isInstanceOfSatisfying(TeamManagerRequiredException.class, required -> assertThat(required.handovers())
                        .singleElement()
                        .extracting(ScheduleHandover::candidates)
                        .isEqualTo(List.of(hyunwoo.id(), seoyeon.id())));

        leaveTeam.leave(minji.id(), team, Map.of(review.id(), seoyeon.id()));

        assertThat(teamStore.members(team)).extracting(TeamMember::userId).doesNotContain(minji.id());
        assertThat(schedules.findById(review.id()).orElseThrow().userId()).isEqualTo(seoyeon.id());
        assertThat(access.of(seoyeon.id(), review.id()).teamPlace()).contains(MyPlace.CREATOR);
        assertThat(inCalendarOf(seoyeon.id())).containsExactly(review.id());
        assertThat(inCalendarOf(hyunwoo.id())).containsExactly(review.id());
        assertThat(inCalendarOf(minji.id())).isEmpty();
        assertThat(pushed).containsExactly(seoyeon.id() + " ‘디자인 리뷰’의 관리자가 됐어요.");
    }

    @Test
    void aKickedCreatorsSchedulesGoToTheirEarliestParticipantAndTheirOwnRowsAreRemoved() {
        Schedule review = createdBy(minji.id(), meeting("디자인 리뷰", TOMORROW));
        answer.answer(seoyeon.id(), review.id(), TeamScheduleAnswer.JOIN);
        answer.answer(hyunwoo.id(), review.id(), TeamScheduleAnswer.JOIN);
        Schedule retro = createdBy(hyunwoo.id(), meeting("스프린트 회고", LAST_WEEK));
        answer.answer(minji.id(), retro.id(), TeamScheduleAnswer.JOIN);

        kick.kick(leader.id(), team, minji.id());

        assertThat(schedules.findById(review.id()).orElseThrow().userId()).isEqualTo(seoyeon.id());
        assertThat(members.find(retro.id(), minji.id())).isEmpty();
        assertThat(inCalendarOf(minji.id())).isEmpty();
    }

    @Test
    void aRecurringScheduleWithFutureOccurrencesBlocksDeletingAndEndingTheTeam() {
        Schedule daily = createdBy(minji.id(), recurring("스탠드업", LAST_WEEK, null));
        createdBy(minji.id(), meeting("지난 회의", LAST_WEEK));

        assertThatThrownBy(() -> deleteTeam.delete(leader.id(), team))
                .isInstanceOfSatisfying(
                        TeamHasUpcomingSchedulesException.class, blocked -> assertThat(blocked.schedules())
                                .singleElement()
                                .satisfies(upcoming -> {
                                    assertThat(upcoming.scheduleId()).isEqualTo(daily.id());
                                    assertThat(upcoming.creatorId()).isEqualTo(minji.id());
                                }));
        long version = teamStore.team(team).version();
        TeamDraft endsSoon = new TeamDraft(
                "Omnime 프로젝트팀",
                null,
                null,
                "#FF8A00",
                null,
                JoinPolicy.AUTO,
                NOW.plusSeconds(86400),
                EndPolicy.ARCHIVE);
        assertThatThrownBy(() -> editTeam.edit(leader.id(), team, version, endsSoon, false))
                .isInstanceOfSatisfying(
                        TeamEndsBeforeSchedulesException.class,
                        blocked -> assertThat(blocked.latestScheduleEnd()).isEqualTo(TeamSchedules.ENDLESS));
    }

    @Test
    void onlyPastSchedulesLetTheTeamBeDeletedHiddenRestoredAndPurged() {
        Schedule daily = createdBy(minji.id(), recurring("스탠드업", LAST_WEEK.minusDays(10), LAST_WEEK));
        Schedule past = createdBy(minji.id(), meeting("지난 회의", LAST_WEEK));
        answer.answer(hyunwoo.id(), past.id(), TeamScheduleAnswer.JOIN);

        deleteTeam.delete(leader.id(), team);
        // 숨김은 모임 상태를 조인해 읽는다(재설계 PR-D) — 메모리 기록은 모임 상태를 모르니 저장소가 읽을 모양을 따라 적는다.
        records.hideTeam(team, clock.instant());

        assertThat(records.teamOf(past.id()).orElseThrow().isHidden()).isTrue();
        assertThat(records.teamOf(daily.id()).orElseThrow().isHidden()).isTrue();

        restoreTeam.restore(leader.id(), team);
        records.unhideTeam(team);

        assertThat(records.teamOf(past.id()).orElseThrow().isHidden()).isFalse();

        deleteTeam.delete(leader.id(), team);
        clock.advance(Duration.ofDays(8));
        lifecycle.purgeDue(10);

        assertThat(schedules.findById(past.id())).isEmpty();
        assertThat(schedules.findById(daily.id())).isEmpty();
        assertThat(records.ofTeam(team)).isEmpty();
    }

    private void join(UUID userId) {
        clock.advance(Duration.ofMinutes(1));
        String token =
                teamStore.read(team).orElseThrow().revealInvite().orElseThrow().token();
        joinTeam.join(userId, InviteKey.token(token));
    }

    private Schedule createdBy(UUID creator, NewSchedule schedule) {
        return createSchedule.create(
                creator,
                team,
                new NewTeamSchedule(schedule, TeamCategoryType.PLAIN, TeamAudience.ALL, List.of(), null));
    }

    private List<UUID> inCalendarOf(UUID userId) {
        return calendar.findOverlapping(userId, TOMORROW.minusDays(30), TOMORROW.plusDays(1)).stream()
                .map(Schedule::id)
                .toList();
    }

    private SendPushNotification sender() {
        InMemoryActiveUsers active = new InMemoryActiveUsers();
        List.of(leader, minji, hyunwoo, seoyeon).forEach(user -> active.with(user.id()));
        return new SendPushNotification(
                active,
                (userId, category) -> category == NotificationCategory.TEAM,
                new com.jaeychoi.omnime.domain.notification.PushDeliveryLedger() {
                    @Override
                    public boolean claim(
                            UUID userId, com.jaeychoi.omnime.domain.notification.NotificationKey key, Instant now) {
                        return true;
                    }

                    @Override
                    public void release(UUID userId, com.jaeychoi.omnime.domain.notification.NotificationKey key) {}

                    @Override
                    public void forgetSentBefore(Instant threshold) {}
                },
                (userId, notification) -> {
                    pushed.add(userId + " " + notification.body());
                    return PushDelivery.NONE;
                },
                clock);
    }

    private static NewSchedule meeting(String title, OffsetDateTime startAt) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }

    private static NewSchedule recurring(String title, OffsetDateTime startAt, OffsetDateTime until) {
        return new NewSchedule(
                title,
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

    /** 시험이 움직이는 시계 — 들어온 차례와 삭제 대기 7일을 넘긴다. */
    private static final class Ticking extends Clock {

        private Instant now;

        Ticking(Instant now) {
            this.now = now;
        }

        void advance(Duration duration) {
            now = now.plus(duration);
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
