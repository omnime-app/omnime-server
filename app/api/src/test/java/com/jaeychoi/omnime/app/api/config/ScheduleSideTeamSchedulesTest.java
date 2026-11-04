package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.roster.FixedRosterTeams;
import com.jaeychoi.omnime.domain.roster.InMemoryRosters;
import com.jaeychoi.omnime.domain.roster.RosterLimits;
import com.jaeychoi.omnime.domain.roster.manage.EditRosterMembers;
import com.jaeychoi.omnime.domain.roster.manage.RosterGate;
import com.jaeychoi.omnime.domain.roster.publish.RosterCalendar;
import com.jaeychoi.omnime.domain.roster.publish.RosterEvents;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestKind;
import com.jaeychoi.omnime.domain.schedule.team.TeamRequestStatus;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRequest;
import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;
import com.jaeychoi.omnime.domain.schedule.team.handover.DetachFromTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.FindUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.HideTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.InMemoryTeamScheduleOwners;
import com.jaeychoi.omnime.domain.schedule.team.list.CountOpenUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.GlanceMyTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollJoinedVia;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.InMemoryTimePolls;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.TeamTimePollEvents;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AdjustTimePollsToTeam;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;

/**
 * 모임 쪽 창구의 값 옮기기 — 끝없는 반복은 {@link TeamSchedules#ENDLESS}로, 고른 관리자와 자동 넘기기는 일정 쪽의 고른 표로, 떠날 때
 * 기념일의 "뺐다" 표식이 지워진다. 규칙 자체는 {@code domain:schedule}의 시험이 본다.
 */
class ScheduleSideTeamSchedulesTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final OffsetDateTime TOMORROW = OffsetDateTime.parse("2026-10-05T14:00:00+09:00");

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

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final InMemoryTimePolls timePolls = new InMemoryTimePolls();
    private final IncludeInTeamAnniversaries anniversaries = new IncludeInTeamAnniversaries(records, links, CLOCK);
    private final ScheduleSideTeamSchedules side = new ScheduleSideTeamSchedules(
            new FindUpcomingTeamSchedules(records, schedules, overrides, members, CLOCK),
            new DetachFromTeamSchedules(
                    records,
                    schedules,
                    overrides,
                    members,
                    links,
                    new InMemoryTeamScheduleOwners(schedules, members, records),
                    anniversaries,
                    AfterSomeoneLeft.nothing(),
                    TeamScheduleEvents.NONE,
                    CLOCK),
            new HideTeamSchedules(records),
            anniversaries,
            new GlanceMyTeamSchedules(
                    records, schedules, new ListScheduleOccurrences(schedules, overrides, 92, records), 92, CLOCK),
            new CountOpenUpcomingTeamSchedules(new InMemoryTeamScheduleQueries(schedules, members, records), CLOCK),
            new AdjustTimePollsToTeam(timePolls, TeamTimePollEvents.NONE, CLOCK),
            NO_ROSTERS);
    private final UUID team = UUID.randomUUID();
    private final UUID creator = UUID.randomUUID();
    private final UUID amy = UUID.randomUUID();
    private final UUID ben = UUID.randomUUID();

    ScheduleSideTeamSchedulesTest() {
        records.memberships =
                (scheduleId, userId) -> members.find(scheduleId, userId).isPresent();
    }

    @Test
    void keepsTimePollsInStepWithTheTeam() {
        TimePoll poll = TimePoll.create(
                creator,
                team,
                new NewTimePoll(
                        "회식",
                        TeamCategoryType.PLAIN,
                        TeamAudience.ALL,
                        List.of(),
                        null,
                        TimePollUnit.DAY,
                        TimePollDateMode.DATES,
                        List.of(LocalDate.of(2026, 10, 15)),
                        null,
                        null,
                        null,
                        null,
                        null,
                        1,
                        null,
                        "Asia/Seoul",
                        null,
                        null,
                        List.of(),
                        TimePollReply.nothingWorks(),
                        null),
                TeamAudience.ALL,
                true,
                NOW);
        timePolls.create(
                poll,
                List.of(
                        TimePollMember.asked(creator, TimePollJoinedVia.CREATED),
                        TimePollMember.asked(amy, TimePollJoinedVia.ASKED)));

        side.memberJoined(team, ben);
        assertThat(timePolls.membersOf(poll.id()))
                .extracting(TimePollMember::userId)
                .contains(ben);
        side.detach(team, ben, ScheduleManagers.automatic());
        assertThat(timePolls.membersOf(poll.id()))
                .extracting(TimePollMember::userId)
                .doesNotContain(ben);

        side.archived(team);

        assertThat(timePolls.find(poll.id()).orElseThrow().status()).isEqualTo(TimePollStatus.CANCELED);
    }

    @Test
    void anEndlessRecurrenceIsTheEndlessLatestEnd() {
        Schedule meeting = teamSchedule(ScheduleRecurrence.NONE);

        assertThat(side.latestUpcomingEndOf(team)).contains(meeting.endAt().toInstant());
        assertThat(side.upcomingOf(team)).singleElement().satisfies(upcoming -> {
            assertThat(upcoming.scheduleId()).isEqualTo(meeting.id());
            assertThat(upcoming.creatorId()).isEqualTo(creator);
        });

        teamSchedule(ScheduleRecurrence.WEEKLY);

        assertThat(side.latestUpcomingEndOf(team)).contains(TeamSchedules.ENDLESS);
    }

    @Test
    void handoverCandidatesAndChosenManagersCrossOverAsTheyAre() {
        Schedule meeting = teamSchedule(ScheduleRecurrence.NONE);
        members.join(meeting.id(), amy, ScheduleRole.EDITOR);
        members.join(meeting.id(), ben, ScheduleRole.EDITOR);

        assertThat(side.handoverNeededBy(team, creator))
                .singleElement()
                .satisfies(handover -> assertThat(handover.candidates()).containsExactly(amy, ben));

        side.detach(team, creator, ScheduleManagers.chosen(Map.of(meeting.id(), ben)));

        assertThat(schedules.findById(meeting.id()).orElseThrow().userId()).isEqualTo(ben);
    }

    @Test
    void automaticHandoverPicksTheEarliestParticipant() {
        Schedule meeting = teamSchedule(ScheduleRecurrence.NONE);
        members.join(meeting.id(), amy, ScheduleRole.EDITOR);
        members.join(meeting.id(), ben, ScheduleRole.EDITOR);

        side.detach(team, creator, ScheduleManagers.automatic());

        assertThat(schedules.findById(meeting.id()).orElseThrow().userId()).isEqualTo(amy);
    }

    @Test
    void detachingClearsTheAnniversaryOptOutMarkers() {
        UUID birthday = UUID.randomUUID();
        records.attach(birthday, creator, team, TeamAudience.ALL, true, TeamCategoryType.ANNIVERSARY);
        records.save(TeamScheduleRequest.pending(birthday, amy, TeamRequestKind.INVITE, null, NOW)
                .decided(TeamRequestStatus.CANCELED, amy, NOW));

        side.detach(team, amy, ScheduleManagers.automatic());

        assertThat(records.requestsOf(birthday, amy)).isEmpty();
    }

    @Test
    void glancesCrossOverAsTheNextOccurrenceAndTheApplicationCount() {
        Schedule meeting = teamSchedule(ScheduleRecurrence.NONE);
        records.save(TeamScheduleRequest.pending(meeting.id(), amy, TeamRequestKind.APPLY, null, NOW));
        UUID quiet = UUID.randomUUID();

        Map<UUID, TeamScheduleGlance> glances = side.summariesFor(creator, Set.of(team, quiet));

        assertThat(glances).containsOnlyKeys(team);
        assertThat(glances.get(team).pendingApplications()).isEqualTo(1);
        assertThat(glances.get(team).next()).hasValueSatisfying(next -> {
            assertThat(next.scheduleId()).isEqualTo(meeting.id());
            assertThat(next.title()).isEqualTo("디자인 리뷰");
            assertThat(next.startAt()).isEqualTo(TOMORROW.toInstant());
            assertThat(next.endAt()).isEqualTo(TOMORROW.plusHours(1).toInstant());
            assertThat(next.allDay()).isFalse();
            assertThat(next.categoryType()).isEqualTo("PLAIN");
        });
        assertThat(TeamSchedules.NONE.summariesFor(creator, Set.of(team))).isEmpty();
    }

    /** 멤버가 아닌 사람에게 알리는 앞으로 일정 수 — 멤버 모두에게 보낸 것만 세고, 고른 멤버 일정·숨긴 일정은 빼며, 없는 모임은 결과에 없다. */
    @Test
    void openUpcomingCountsCrossOverForEveryoneSchedulesOnly() {
        teamSchedule(ScheduleRecurrence.NONE);
        teamSchedule(ScheduleRecurrence.WEEKLY);
        Schedule selected = teamSchedule(ScheduleRecurrence.NONE);
        records.attach(selected.id(), creator, team, TeamAudience.SELECTED, true);
        Schedule hidden = teamSchedule(ScheduleRecurrence.NONE);
        records.hide(hidden.id(), NOW);
        UUID quiet = UUID.randomUUID();

        assertThat(side.openUpcomingCountsOf(Set.of(team, quiet))).containsOnly(Map.entry(team, 2));
        assertThat(TeamSchedules.NONE.openUpcomingCountsOf(Set.of(team))).isEmpty();
    }

    private Schedule teamSchedule(ScheduleRecurrence recurrence) {
        Schedule schedule = schedules.save(Schedule.create(
                creator,
                new NewSchedule(
                        "디자인 리뷰",
                        null,
                        TOMORROW,
                        TOMORROW.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        null)));
        records.attach(schedule.id(), creator, team, TeamAudience.ALL, true);
        return schedule;
    }
}
