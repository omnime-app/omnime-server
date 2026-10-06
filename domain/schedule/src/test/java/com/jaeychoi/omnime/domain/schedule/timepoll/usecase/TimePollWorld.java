package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.conflict.FindScheduleConflicts;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulesWithJoined;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.InMemoryTimePolls;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

/**
 * 시간 투표 시험의 바탕 — 모임 하나(모임장 LEADER, 멤버 CREATOR·AMY·BEN)와 대역·유스케이스 한 벌. 지금은 2026-10-06(화) 12:00
 * 서울이고, 기본 투표는 10월 15~17일 오후 6시~10시 사이 2시간이다. 시험은 신경 쓰는 것만 말한다.
 */
final class TimePollWorld {

    static final Instant NOW = Instant.parse("2026-10-06T03:00:00Z");
    static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    static final LocalDate OCT_15 = LocalDate.of(2026, 10, 15);
    static final LocalDate OCT_16 = LocalDate.of(2026, 10, 16);
    static final LocalDate OCT_17 = LocalDate.of(2026, 10, 17);
    static final UUID LEADER = UUID.randomUUID();
    static final UUID CREATOR = UUID.randomUUID();
    static final UUID AMY = UUID.randomUUID();
    static final UUID BEN = UUID.randomUUID();
    static final UUID STRANGER = UUID.randomUUID();

    final MutableClock clock = new MutableClock(NOW);
    final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    final InMemoryTimePolls polls = new InMemoryTimePolls();
    final RecordingTeamTimePollEvents events = new RecordingTeamTimePollEvents();

    private final SchedulesWithJoined visible =
            new SchedulesWithJoined(schedules, schedules, members, Set.of("TODO"), records);
    final FindScheduleConflicts conflicts = new FindScheduleConflicts(
            visible,
            new ListScheduleOccurrences(visible, new InMemoryScheduleOccurrenceOverrides(schedules), 92, records),
            members,
            92,
            clock);

    final CreateTimePoll create = new CreateTimePoll(polls, teams, events, clock);
    final AnswerTimePoll answer = new AnswerTimePoll(polls, events, clock);
    final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    final ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, teams);
    final CreateTeamSchedule createTeamSchedule =
            new CreateTeamSchedule(schedules, teams, records, links, TeamScheduleEvents.NONE, clock);
    final CloseTimePoll close = new CloseTimePoll(polls, events, clock);
    final DecideTimePoll decide = new DecideTimePoll(polls, createTeamSchedule, events, clock);
    final ChangeTimePollDeadline changeDeadline = new ChangeTimePollDeadline(polls, clock);
    final RemindTimePoll remind = new RemindTimePoll(polls, events, clock);
    final CancelTimePoll cancel = new CancelTimePoll(polls, events, clock);
    final ViewTimePoll view = new ViewTimePoll(polls, members, teams, conflicts);
    final ListTeamTimePolls list = new ListTeamTimePolls(polls, members, teams, clock);
    final ListMyTimePollRequests requests = new ListMyTimePollRequests(polls, members, teams);
    final ApplyTimePoll apply = new ApplyTimePoll(polls, teams);
    final AdjustTimePollsToTeam adjust = new AdjustTimePollsToTeam(polls, events, clock);
    final AdvanceTimePolls advance = new AdvanceTimePolls(polls, new AdvanceTimePoll(polls, events, clock), clock);

    final UUID team = teams.team("디자인팀", LEADER);

    TimePollWorld() {
        members.teamRecords = records;
        members.clock = clock;
        records.memberships =
                (scheduleId, userId) -> members.find(scheduleId, userId).isPresent();
        teams.join(team, CREATOR, TeamMemberRole.MEMBER);
        teams.join(team, AMY, TeamMemberRole.MEMBER);
        teams.join(team, BEN, TeamMemberRole.MEMBER);
        members.nicknames.put(LEADER, "모임장");
        members.nicknames.put(CREATOR, "민지");
        members.nicknames.put(AMY, "현우");
        members.nicknames.put(BEN, "서연");
    }

    /** 10월 15~17일 오후 6시~10시 사이 2시간, 멤버 모두, 만든 사람은 15일 6시~8시를 칠했다. */
    static Draft evening() {
        return new Draft();
    }

    TimePoll created() {
        return create.create(CREATOR, team, evening().build());
    }

    /** 그날 그 시각(서울)의 30분 칸. */
    static TimePollCell slot(LocalDate day, int hour, int minute) {
        return TimePollCell.slot(day.atTime(hour, minute).atZone(SEOUL).toInstant());
    }

    /** 그날 그 시각부터 30분 칸 {@code count}개. */
    static List<TimePollCell> slots(LocalDate day, int hour, int minute, int count) {
        OffsetDateTime first = day.atTime(hour, minute).atZone(SEOUL).toOffsetDateTime();
        return java.util.stream.IntStream.range(0, count)
                .mapToObj(index ->
                        TimePollCell.slot(first.plusMinutes(30L * index).toInstant()))
                .toList();
    }

    /** 만들기 입력 — 기본값을 들고 시험이 바꿀 칸만 바꾼다. */
    static final class Draft {
        TeamCategoryType categoryType = TeamCategoryType.PLAIN;
        TeamAudience audience = TeamAudience.ALL;
        List<UUID> targets = List.of();
        Boolean applyOpen;
        TimePollUnit unit = TimePollUnit.TIME;
        TimePollDateMode dateMode = TimePollDateMode.DATES;
        List<LocalDate> dates = List.of(OCT_15, OCT_16, OCT_17);
        LocalDate rangeStart;
        LocalDate rangeEnd;
        LocalTime windowStart = LocalTime.of(18, 0);
        LocalTime windowEnd = LocalTime.of(22, 0);
        Integer durationMinutes = 120;
        Integer durationDays;
        Instant deadlineAt;
        TimePollReply creatorAnswer = TimePollReply.of(slots(OCT_15, 18, 0, 4));
        UUID replaces;

        Draft type(TeamCategoryType value) {
            categoryType = value;
            return this;
        }

        Draft selected(UUID... chosen) {
            audience = TeamAudience.SELECTED;
            targets = Arrays.asList(chosen);
            return this;
        }

        Draft dates(LocalDate... days) {
            dateMode = TimePollDateMode.DATES;
            dates = Arrays.asList(days);
            return this;
        }

        Draft range(LocalDate start, LocalDate end) {
            dateMode = TimePollDateMode.RANGE;
            rangeStart = start;
            rangeEnd = end;
            return this;
        }

        Draft window(LocalTime start, LocalTime end, Integer minutes) {
            windowStart = start;
            windowEnd = end;
            durationMinutes = minutes;
            return this;
        }

        Draft days(int count, TimePollReply answer) {
            unit = TimePollUnit.DAY;
            durationDays = count;
            creatorAnswer = answer;
            return this;
        }

        Draft deadline(Instant at) {
            deadlineAt = at;
            return this;
        }

        Draft answer(TimePollReply reply) {
            creatorAnswer = reply;
            return this;
        }

        /** 다른 날짜로 다시 묻는다 — 이 옛 투표를 갈음한다. */
        Draft replacing(UUID pollId) {
            replaces = pollId;
            return this;
        }

        NewTimePoll build() {
            return new NewTimePoll(
                    "회식",
                    categoryType,
                    audience,
                    targets,
                    applyOpen,
                    unit,
                    dateMode,
                    dates,
                    rangeStart,
                    rangeEnd,
                    windowStart,
                    windowEnd,
                    durationMinutes,
                    durationDays,
                    deadlineAt,
                    "Asia/Seoul",
                    "강남역",
                    null,
                    List.of(60),
                    creatorAnswer,
                    replaces);
        }
    }

    /** 시험이 앞으로 돌리는 시계. */
    static final class MutableClock extends Clock {

        private Instant now;

        MutableClock(Instant now) {
            this.now = now;
        }

        void advance(java.time.Duration by) {
            now = now.plus(by);
        }

        void set(Instant at) {
            now = at;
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
