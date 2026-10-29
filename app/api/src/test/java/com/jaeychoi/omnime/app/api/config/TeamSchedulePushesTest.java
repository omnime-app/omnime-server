package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.notification.InMemoryActiveUsers;
import com.jaeychoi.omnime.domain.notification.NotificationCategory;
import com.jaeychoi.omnime.domain.notification.NotificationKey;
import com.jaeychoi.omnime.domain.notification.PushDelivery;
import com.jaeychoi.omnime.domain.notification.PushDeliveryLedger;
import com.jaeychoi.omnime.domain.notification.PushNotification;
import com.jaeychoi.omnime.domain.notification.SendPushNotification;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.DeleteOrLeaveSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.IncludeInTeamAnniversaries;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.handover.DetachFromTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.handover.InMemoryTeamScheduleOwners;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamInvite;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamReconfirm;
import com.jaeychoi.omnime.domain.schedule.team.respond.ApplyToTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.DecideTeamApplication;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.support.common.AfterCommit;

/**
 * 모임 일정 알림 — 일정 쪽 유스케이스가 실제로 부르는 길로 일으켜, 화면 문서의 문구 그대로, 받을 사람에게만(한 사람 제외), 커밋된
 * 뒤에만, "모임" 알림을 끈 사람에게는 보내지 않는지 본다. 시간 변경은 받는 사람의 시간대로 쓰고 같은 값으로는 다시 보내지 않는다.
 */
class TeamSchedulePushesTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final OffsetDateTime OCT_6 = OffsetDateTime.parse("2026-10-06T14:00:00+09:00");
    private static final String TEAM_NAME = "Omnime 프로젝트팀";

    private final User leader = User.create("재용", SEOUL);
    private final User minji = User.create("민지", SEOUL);
    private final User hyunwoo = User.create("현우", SEOUL);
    private final User seoyeon = User.create("서연", ZoneOffset.UTC);
    private final UUID creator = minji.id();
    private final UUID amy = hyunwoo.id();
    private final UUID ben = seoyeon.id();

    private final List<Sent> sent = new ArrayList<>();
    private final Set<UUID> teamOff = new HashSet<>();
    private final Commit commit = new Commit();
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, teams);
    private final TeamSchedulePushes pushes = new TeamSchedulePushes(
            sender(),
            members,
            schedules,
            overrides,
            records,
            teams,
            InMemoryUsers.with(leader, minji, hyunwoo, seoyeon),
            commit);

    private final CreateTeamSchedule create = new CreateTeamSchedule(schedules, teams, records, links, pushes, CLOCK);
    private final AnswerTeamInvite answer = new AnswerTeamInvite(access, links, records, teams, pushes, CLOCK);
    private final ApplyToTeamSchedule apply =
            new ApplyToTeamSchedule(access, schedules, links, records, teams, pushes, CLOCK);
    private final DecideTeamApplication decide =
            new DecideTeamApplication(access, links, records, teams, pushes, CLOCK);
    private final DeleteOrLeaveSchedule deleteOrLeave = new DeleteOrLeaveSchedule(
            access, new DeleteSchedule(schedules), members, AfterSomeoneLeft.nothing(), records, pushes, CLOCK);
    private final AnswerTeamReconfirm reconfirm =
            new AnswerTeamReconfirm(access, links, records, teams, deleteOrLeave, AfterSomeoneLeft.nothing(), CLOCK);
    private final TeamScheduleChanges changes = new TeamScheduleChanges(records, members, pushes, CLOCK);
    private final IncludeInTeamAnniversaries anniversaries = new IncludeInTeamAnniversaries(records, links, CLOCK);
    private final DetachFromTeamSchedules detach = new DetachFromTeamSchedules(
            records,
            schedules,
            overrides,
            members,
            links,
            new InMemoryTeamScheduleOwners(schedules, members, records),
            anniversaries,
            AfterSomeoneLeft.nothing(),
            pushes,
            CLOCK);

    private final UUID team = teams.team(TEAM_NAME, leader.id());

    TeamSchedulePushesTest() {
        members.teamRecords = records;
        members.clock = CLOCK;
        records.memberships =
                (scheduleId, userId) -> members.find(scheduleId, userId).isPresent();
        teams.join(team, creator, TeamMemberRole.MEMBER);
        teams.join(team, amy, TeamMemberRole.MEMBER);
        teams.join(team, ben, TeamMemberRole.MEMBER);
        members.nicknames.put(leader.id(), "재용");
        members.nicknames.put(creator, "민지");
        members.nicknames.put(amy, "현우");
        members.nicknames.put(ben, "서연");
    }

    @Test
    void asksEveryInviteeAfterCommitOnlyButNotTheCreator() {
        Schedule review = selected(meeting("디자인 리뷰", OCT_6), amy, ben);

        assertThat(sent).as("nothing before the commit").isEmpty();

        commit.commit();

        assertThat(sent)
                .containsExactlyInAnyOrder(
                        new Sent(amy, TEAM_NAME, "민지 님이 ‘디자인 리뷰’ 참여를 요청했어요.", data("team_schedule_requested", review)),
                        new Sent(ben, TEAM_NAME, "민지 님이 ‘디자인 리뷰’ 참여를 요청했어요.", data("team_schedule_requested", review)));
    }

    @Test
    void aRolledBackCreateSendsNothing() {
        selected(meeting("디자인 리뷰", OCT_6), amy);

        commit.rollback();
        commit.commit();

        assertThat(sent).isEmpty();
    }

    @Test
    void tellsTheCreatorAboutDeclineSwitchToJoinAndLeaving() {
        Schedule meeting = selected(meeting("프로젝트 회의", OCT_6), amy);
        commit.commit();
        sent.clear();

        answer.answer(amy, meeting.id(), TeamScheduleAnswer.DECLINE);
        answer.answer(amy, meeting.id(), TeamScheduleAnswer.JOIN);
        deleteOrLeave.leave(amy, meeting.id());
        commit.commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body, sentType())
                .containsExactly(
                        tuple(creator, "현우 님이 ‘프로젝트 회의’ 참여를 거절했어요.", "team_schedule_declined"),
                        tuple(creator, "현우 님이 ‘프로젝트 회의’에 참여하기로 바꿨어요.", "team_schedule_rejoined"),
                        tuple(creator, "현우 님이 ‘프로젝트 회의’에서 나갔어요.", "team_schedule_left"));
    }

    @Test
    void aSeriesReconfirmDeclineReadsAsADeclineAndAnOccurrenceDeclineIsSilent() {
        Schedule meeting = joinedByAmyAndBen("프로젝트 회의");
        moveSeries(creator, meeting, at("2026-10-06T15:00"), at("2026-10-06T17:00"), meeting.location());
        commit.commit();
        sent.clear();

        reconfirm.answer(amy, meeting.id(), null, TeamScheduleAnswer.DECLINE);
        commit.commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body, sentType())
                .containsExactly(tuple(creator, "현우 님이 ‘프로젝트 회의’ 참여를 거절했어요.", "team_schedule_declined"));
    }

    @Test
    void tellsTheOwnerAboutAnApplicationAndTheApplicantAboutTheDecision() {
        Schedule retro = selected(meeting("스프린트 회고", OCT_6), amy);
        Schedule workshop = selected(meeting("디자인 워크숍", OCT_6), amy);
        commit.commit();
        sent.clear();

        apply.apply(ben, retro.id());
        decide.accept(creator, retro.id(), ben);
        apply.apply(ben, workshop.id());
        decide.decline(creator, workshop.id(), ben);
        commit.commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body, sentType())
                .containsExactly(
                        tuple(creator, "서연 님이 ‘스프린트 회고’ 참여를 신청했어요.", "team_schedule_applied"),
                        tuple(ben, "‘스프린트 회고’ 참여가 승인돼 내 캘린더에 추가됐어요.", "team_schedule_apply_approved"),
                        tuple(creator, "서연 님이 ‘디자인 워크숍’ 참여를 신청했어요.", "team_schedule_applied"),
                        tuple(ben, "‘디자인 워크숍’ 참여 신청이 거절됐어요.", "team_schedule_apply_declined"));
    }

    @Test
    void tellsTheParticipantsButNotTheOwnerThatTheScheduleIsDeleted() {
        Schedule meeting = joinedByAmyAndBen("프로젝트 회의");

        deleteOrLeave.delete(creator, meeting.id());
        commit.commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body, sentType())
                .containsExactlyInAnyOrder(
                        tuple(amy, "‘프로젝트 회의’가 삭제됐어요.", "team_schedule_deleted"),
                        tuple(ben, "‘프로젝트 회의’가 삭제됐어요.", "team_schedule_deleted"));
    }

    @Test
    void tellsTheNewManagerAfterTheCreatorLeaves() {
        Schedule retro = joinedByAmyAndBen("스프린트 회고");

        detach.detach(team, creator, Map.of(retro.id(), ben));
        commit.commit();

        assertThat(sent)
                .containsExactly(
                        new Sent(ben, TEAM_NAME, "‘스프린트 회고’의 관리자가 됐어요.", data("schedule_manager_assigned", retro)));
    }

    @Test
    void asksAgainInEachRecipientsTimezoneAndSkipsTheEditorAndOwner() {
        Schedule meeting = joinedByAmyAndBen("프로젝트 회의");

        moveSeries(amy, meeting, at("2026-10-06T15:00"), at("2026-10-06T17:00"), meeting.location());
        commit.commit();

        assertThat(sent)
                .containsExactly(new Sent(
                        ben,
                        TEAM_NAME,
                        "‘프로젝트 회의’ 시간이 오전 6시~8시로 바뀌었어요. 참여 여부를 다시 알려 주세요.",
                        data("team_schedule_time_changed", meeting)));

        sent.clear();
        moveSeries(creator, current(meeting), at("2026-10-06T16:00"), at("2026-10-06T18:00"), meeting.location());
        moveSeries(creator, current(meeting), at("2026-10-06T15:00"), at("2026-10-06T17:00"), meeting.location());
        commit.commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body)
                .containsExactly(
                        tuple(amy, "‘프로젝트 회의’ 시간이 오후 4시~6시로 바뀌었어요. 참여 여부를 다시 알려 주세요."),
                        tuple(ben, "‘프로젝트 회의’ 시간이 오전 7시~9시로 바뀌었어요. 참여 여부를 다시 알려 주세요."),
                        tuple(amy, "‘프로젝트 회의’ 시간이 오후 3시~5시로 바뀌었어요. 참여 여부를 다시 알려 주세요."));
    }

    @Test
    void namesTheDayWhenTheDayChangesAndTheDatesForAllDaySchedules() {
        Schedule meeting = joinedByAmyAndBen("프로젝트 회의");

        moveSeries(creator, meeting, at("2026-10-07T15:00"), at("2026-10-07T17:00"), meeting.location());
        Schedule trip = moveSeries(
                creator, current(meeting), at("2026-10-16T00:00"), at("2026-10-19T00:00"), meeting.location(), true);
        commit.commit();

        assertThat(sent)
                .filteredOn(push -> push.user().equals(amy))
                .extracting(Sent::body)
                .containsExactly(
                        "‘프로젝트 회의’ 시간이 10월 7일 오후 3시~5시로 바뀌었어요. 참여 여부를 다시 알려 주세요.",
                        "‘프로젝트 회의’ 날짜가 10월 16일~18일로 바뀌었어요. 참여 여부를 다시 알려 주세요.");
        assertThat(trip.allDay()).isTrue();
    }

    @Test
    void tellsEveryoneButTheEditorAboutANewPlace() {
        Schedule meeting = joinedByAmyAndBen("프로젝트 회의");

        moveSeries(amy, meeting, meeting.startAt(), meeting.endAt(), "회의실 B");
        moveSeries(amy, current(meeting), meeting.startAt(), meeting.endAt(), "강당");
        moveSeries(amy, current(meeting), meeting.startAt(), meeting.endAt(), null);
        commit.commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body, sentType())
                .containsExactly(
                        tuple(creator, "‘프로젝트 회의’ 장소가 ‘회의실 B’로 바뀌었어요.", "team_schedule_place_changed"),
                        tuple(ben, "‘프로젝트 회의’ 장소가 ‘회의실 B’로 바뀌었어요.", "team_schedule_place_changed"),
                        tuple(creator, "‘프로젝트 회의’ 장소가 ‘강당’으로 바뀌었어요.", "team_schedule_place_changed"),
                        tuple(ben, "‘프로젝트 회의’ 장소가 ‘강당’으로 바뀌었어요.", "team_schedule_place_changed"),
                        tuple(creator, "‘프로젝트 회의’ 장소가 삭제됐어요.", "team_schedule_place_changed"),
                        tuple(ben, "‘프로젝트 회의’ 장소가 삭제됐어요.", "team_schedule_place_changed"));
    }

    @Test
    void tellsWithoutAskingWhenATodoDeadlineAnAnniversaryOrAChallengeTimeMoves() {
        Schedule report = joinedByAmyAndBen(TeamCategoryType.TODO, allDay("보고서", LocalDate.parse("2026-10-15")));
        Schedule running = joinedByAmyAndBen(TeamCategoryType.CHALLENGE, daily("러닝", at("2026-10-06T06:00")));
        Schedule founding = create.create(
                leader.id(),
                team,
                new NewTeamSchedule(
                        allDay("팀 창립일", LocalDate.parse("2026-10-15")),
                        TeamCategoryType.ANNIVERSARY,
                        TeamAudience.ALL,
                        List.of(),
                        null));

        moveSeries(amy, report, at("2026-10-20T00:00"), at("2026-10-21T00:00"), null, true);
        moveSeries(leader.id(), founding, at("2026-10-20T00:00"), at("2026-10-21T00:00"), null, true);
        moveSeries(creator, running, at("2026-10-06T07:00"), at("2026-10-06T08:00"), null);
        commit.commit();

        assertThat(sent)
                .filteredOn(push -> push.user().equals(creator))
                .extracting(Sent::body, sentType())
                .containsExactly(
                        tuple("‘보고서’ 마감이 10월 20일로 바뀌었어요.", "team_schedule_changed"),
                        tuple("‘팀 창립일’ 날짜가 10월 20일로 바뀌었어요.", "team_schedule_changed"));
        assertThat(sent)
                .filteredOn(push -> push.user().equals(amy))
                .extracting(Sent::body)
                .containsExactly("‘팀 창립일’ 날짜가 10월 20일로 바뀌었어요.", "‘러닝’ 시간이 오전 7시~8시로 바뀌었어요.");
    }

    @Test
    void movingOneOccurrenceAsksOnlyAboutThatOccurrence() {
        Schedule standup = joinedByAmyAndBen(TeamCategoryType.PLAIN, daily("스탠드업", at("2026-10-06T09:00")));
        LocalDate oct8 = LocalDate.parse("2026-10-08");
        ScheduleOccurrenceOverrides.Written written = overrides
                .write(
                        standup.id(),
                        creator,
                        oct8,
                        (schedule, current) -> Optional.of(OccurrenceOverride.of(
                                oct8, at("2026-10-08T11:00"), at("2026-10-08T12:00"), false, null, null)))
                .orElseThrow();

        changes.occurrenceChanged(creator, written, oct8, SEOUL);
        commit.commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body)
                .containsExactlyInAnyOrder(
                        tuple(amy, "‘스탠드업’ 시간이 오전 11시~오후 12시로 바뀌었어요. 참여 여부를 다시 알려 주세요."),
                        tuple(ben, "‘스탠드업’ 시간이 오전 2시~3시로 바뀌었어요. 참여 여부를 다시 알려 주세요."));
    }

    @Test
    void someoneWhoTurnedTeamPushesOffGetsNothing() {
        teamOff.add(amy);

        selected(meeting("디자인 리뷰", OCT_6), amy, ben);
        commit.commit();

        assertThat(sent).extracting(Sent::user).containsExactly(ben);
    }

    private Schedule selected(NewSchedule schedule, UUID... targets) {
        return create.create(
                creator,
                team,
                new NewTeamSchedule(schedule, TeamCategoryType.PLAIN, TeamAudience.SELECTED, List.of(targets), true));
    }

    private Schedule joinedByAmyAndBen(String title) {
        return joinedByAmyAndBen(TeamCategoryType.PLAIN, meeting(title, OCT_6));
    }

    private Schedule joinedByAmyAndBen(TeamCategoryType type, NewSchedule schedule) {
        Schedule created = create.create(
                creator, team, new NewTeamSchedule(schedule, type, TeamAudience.SELECTED, List.of(amy, ben), true));
        answer.answer(amy, created.id(), TeamScheduleAnswer.JOIN);
        answer.answer(ben, created.id(), TeamScheduleAnswer.JOIN);
        commit.commit();
        sent.clear();
        return created;
    }

    private Schedule current(Schedule schedule) {
        return schedules.findById(schedule.id()).orElseThrow();
    }

    private Schedule moveSeries(
            UUID editor, Schedule before, OffsetDateTime startAt, OffsetDateTime endAt, String location) {
        return moveSeries(editor, before, startAt, endAt, location, before.allDay());
    }

    /** 계열을 고쳐 저장하고 "모임 일정이 바뀌었다"를 부른다 — 고치기 유스케이스가 하는 그대로. */
    private Schedule moveSeries(
            UUID editor,
            Schedule before,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            String location,
            boolean allDay) {
        Schedule after = schedules.given(new Schedule(
                before.id(),
                before.userId(),
                before.title(),
                before.description(),
                startAt,
                endAt,
                allDay,
                before.timezone(),
                location,
                before.color(),
                before.categoryId(),
                before.source(),
                before.readOnly(),
                before.interpretationId(),
                before.origin(),
                before.externalCalendar(),
                before.status(),
                before.reminderMinutesBeforeList(),
                before.recurrence(),
                before.recurrenceEndAt(),
                before.recurrenceWeekdays(),
                before.anniversarySinceYear(),
                before.milestoneDays()));
        changes.seriesChanged(editor, before, after);
        return after;
    }

    private static OffsetDateTime at(String seoulLocal) {
        return java.time.LocalDateTime.parse(seoulLocal).atZone(SEOUL).toOffsetDateTime();
    }

    private static NewSchedule meeting(String title, OffsetDateTime startAt) {
        return new NewSchedule(
                title,
                null,
                startAt,
                startAt.plusHours(2),
                false,
                "Asia/Seoul",
                "회의실 A",
                null,
                null,
                List.of(10),
                ScheduleRecurrence.NONE,
                null);
    }

    private static NewSchedule allDay(String title, LocalDate day) {
        return new NewSchedule(
                title,
                null,
                day.atStartOfDay(SEOUL).toOffsetDateTime(),
                day.plusDays(1).atStartOfDay(SEOUL).toOffsetDateTime(),
                true,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null);
    }

    private static NewSchedule daily(String title, OffsetDateTime startAt) {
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
                null);
    }

    private Map<String, String> data(String type, Schedule schedule) {
        return Map.of("type", type, "scheduleId", schedule.id().toString(), "teamId", team.toString());
    }

    private static org.assertj.core.groups.Tuple tuple(Object... values) {
        return org.assertj.core.groups.Tuple.tuple(values);
    }

    private static java.util.function.Function<Sent, String> sentType() {
        return push -> push.data().get("type");
    }

    private SendPushNotification sender() {
        InMemoryActiveUsers active = new InMemoryActiveUsers();
        List.of(leader.id(), creator, amy, ben).forEach(active::with);
        return new SendPushNotification(
                active,
                (userId, category) -> category == NotificationCategory.TEAM && !teamOff.contains(userId),
                new Ledger(),
                (userId, notification) -> {
                    sent.add(Sent.of(userId, notification));
                    return PushDelivery.NONE;
                },
                CLOCK);
    }

    private record Sent(UUID user, String title, String body, Map<String, String> data) {

        static Sent of(UUID user, PushNotification notification) {
            return new Sent(user, notification.title(), notification.body(), notification.data());
        }
    }

    /** 커밋 뒤로 미룬 일을 들고 있다가 시험이 커밋하면 돌린다. */
    private static final class Commit implements AfterCommit {

        private final List<Runnable> pending = new ArrayList<>();

        @Override
        public void run(Runnable action) {
            pending.add(action);
        }

        void commit() {
            List<Runnable> due = List.copyOf(pending);
            pending.clear();
            due.forEach(Runnable::run);
        }

        void rollback() {
            pending.clear();
        }
    }

    private static final class Ledger implements PushDeliveryLedger {

        private final Set<String> claimed = new HashSet<>();

        @Override
        public boolean claim(UUID userId, NotificationKey key, Instant now) {
            return claimed.add(userId + "|" + key.value());
        }

        @Override
        public void release(UUID userId, NotificationKey key) {
            claimed.remove(userId + "|" + key.value());
        }

        @Override
        public void forgetSentBefore(Instant threshold) {}
    }
}
