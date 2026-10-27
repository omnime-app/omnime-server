package com.jaeychoi.omnime.domain.schedule.team;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletedVia;
import com.jaeychoi.omnime.domain.schedule.deletion.ScheduleDeletion;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.handover.DetachFromTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.FindUpcomingTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.HideTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.InMemoryTeamScheduleOwners;
import com.jaeychoi.omnime.domain.schedule.team.list.ListMyTeamRequests;
import com.jaeychoi.omnime.domain.schedule.team.list.ListTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamInvite;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamReconfirm;
import com.jaeychoi.omnime.domain.schedule.team.respond.ApplyToTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.DecideTeamApplication;
import com.jaeychoi.omnime.domain.schedule.team.respond.DismissTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.RejoinTeamAnniversary;
import com.jaeychoi.omnime.domain.schedule.team.respond.ViewTeamScheduleResponses;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 모임 일정 시험의 바탕 — 모임 하나(모임장 LEADER, 멤버 CREATOR·AMY·BEN)와 대역·유스케이스를 한 벌로 묶는다. 시험은 신경 쓰는 것만
 * 말한다.
 */
final class TeamScheduleWorld {

    static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    static final OffsetDateTime TOMORROW = OffsetDateTime.parse("2026-10-05T10:00:00+09:00");
    static final UUID LEADER = UUID.randomUUID();
    static final UUID CREATOR = UUID.randomUUID();
    static final UUID AMY = UUID.randomUUID();
    static final UUID BEN = UUID.randomUUID();
    static final UUID STRANGER = UUID.randomUUID();

    final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    final ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, teams);
    final InMemoryTeamScheduleQueries queries = new InMemoryTeamScheduleQueries(schedules, members, records);
    final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    final RecordingTeamScheduleEvents events = new RecordingTeamScheduleEvents();

    final CreateTeamSchedule create = new CreateTeamSchedule(schedules, teams, records, links, events, clock);
    final IncludeInTeamAnniversaries anniversaries = new IncludeInTeamAnniversaries(records, links, clock);
    final AnswerTeamInvite answer = new AnswerTeamInvite(access, links, records, teams, events, clock);
    final ApplyToTeamSchedule apply = new ApplyToTeamSchedule(access, schedules, links, records, teams, events, clock);
    final DismissTeamSchedule dismiss = new DismissTeamSchedule(access, links, records, teams, clock);
    final DecideTeamApplication decide = new DecideTeamApplication(access, links, records, teams, events, clock);
    final RejoinTeamAnniversary rejoin = new RejoinTeamAnniversary(access, links, records, teams, clock);
    final ViewTeamScheduleResponses responses = new ViewTeamScheduleResponses(access, members, records);
    final ListTeamSchedules list = new ListTeamSchedules(queries, schedules, records, members, teams, clock);
    final ListMyTeamRequests requests = new ListMyTeamRequests(queries, schedules, records, members, teams);
    final DeleteOrLeaveSchedule deleteOrLeave = new DeleteOrLeaveSchedule(
            access, new DeleteSchedule(schedules), members, AfterSomeoneLeft.nothing(), records, events, clock);

    final AnswerTeamReconfirm reconfirm =
            new AnswerTeamReconfirm(access, links, records, teams, deleteOrLeave, AfterSomeoneLeft.nothing(), clock);
    final FindUpcomingTeamSchedules upcoming =
            new FindUpcomingTeamSchedules(records, schedules, overrides, members, clock);
    final DetachFromTeamSchedules detach = new DetachFromTeamSchedules(
            records,
            schedules,
            overrides,
            members,
            links,
            new InMemoryTeamScheduleOwners(schedules, members, records),
            anniversaries,
            AfterSomeoneLeft.nothing(),
            events,
            clock);
    final HideTeamSchedules hiding = new HideTeamSchedules(records, clock);

    final UUID team = teams.team("디자인팀", LEADER);

    TeamScheduleWorld() {
        members.teamRecords = records;
        records.memberships =
                (scheduleId, userId) -> members.find(scheduleId, userId).isPresent();
        records.scheduleDeleter =
                id -> schedules.deleteById(id, ScheduleDeletion.by(null, ScheduleDeletedVia.TEAM_DELETED));
        members.clock = clock;
        teams.join(team, CREATOR, TeamMemberRole.MEMBER);
        teams.join(team, AMY, TeamMemberRole.MEMBER);
        teams.join(team, BEN, TeamMemberRole.MEMBER);
        members.nicknames.put(LEADER, "모임장");
        members.nicknames.put(CREATOR, "민지");
        members.nicknames.put(AMY, "현우");
        members.nicknames.put(BEN, "서연");
    }

    static NewSchedule meeting(OffsetDateTime startAt) {
        return new NewSchedule(
                "디자인 리뷰",
                null,
                startAt,
                startAt.plusHours(1),
                false,
                "Asia/Seoul",
                "회의실 A",
                "#FF0000",
                UUID.randomUUID(),
                List.of(10),
                ScheduleRecurrence.NONE,
                null);
    }

    static NewTeamSchedule toAll(TeamCategoryType type) {
        return new NewTeamSchedule(meeting(TOMORROW), type, TeamAudience.ALL, List.of(), null);
    }

    static NewTeamSchedule toSelected(Boolean applyOpen, UUID... targets) {
        return new NewTeamSchedule(
                meeting(TOMORROW), TeamCategoryType.PLAIN, TeamAudience.SELECTED, List.of(targets), applyOpen);
    }

    Schedule plainToAll() {
        return create.create(CREATOR, team, toAll(TeamCategoryType.PLAIN));
    }

    Schedule selected(Boolean applyOpen, UUID... targets) {
        return create.create(CREATOR, team, toSelected(applyOpen, targets));
    }

    MyPlace placeOf(UUID userId, Schedule schedule) {
        return access.of(userId, schedule.id()).teamPlace().orElseThrow();
    }

    List<TeamScheduleRequest> requestsOf(UUID userId, Schedule schedule) {
        return records.requestsOf(schedule.id(), userId);
    }
}
