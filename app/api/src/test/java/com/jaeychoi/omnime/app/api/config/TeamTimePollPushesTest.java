package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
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
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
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
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.AnswerTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CancelTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CloseTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CreateTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.DecideTimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.RemindTimePoll;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.support.common.AfterCommit;

/**
 * 일정 조율(시간 투표) 알림 — 유스케이스가 실제로 부르는 길로 일으켜, 확정한 문구 그대로, 받는 사람 시간대로, 만든 사람 빼고, 커밋된
 * 뒤에만, 한 번만 보내는지 본다.
 */
class TeamTimePollPushesTest {

    private static final Instant NOW = Instant.parse("2026-10-06T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String TEAM_NAME = "Omnime 프로젝트팀";

    private final User leaderUser = User.create("모임장", ZoneId.of("Asia/Seoul"));
    private final User creatorUser = User.create("민지", ZoneId.of("Asia/Seoul"));
    /** 뉴욕에 사는 멤버 — 시각 문구가 받는 사람 시간대로 바뀌는지 본다. */
    private final User amyUser = User.create("현우", ZoneId.of("America/New_York"));

    private final UUID leader = leaderUser.id();
    private final UUID creator = creatorUser.id();
    private final UUID amy = amyUser.id();

    private final List<Sent> sent = new ArrayList<>();
    private final Set<UUID> teamOff = new HashSet<>();
    private final List<Runnable> pending = new ArrayList<>();
    private final AfterCommit afterCommit = pending::add;
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final InMemoryTimePolls polls = new InMemoryTimePolls();
    private final TeamTimePollPushes pushes = new TeamTimePollPushes(
            sender(), members, teams, InMemoryUsers.with(leaderUser, creatorUser, amyUser), afterCommit);
    private final CreateTimePoll create = new CreateTimePoll(polls, teams, pushes, CLOCK);
    private final AnswerTimePoll answer = new AnswerTimePoll(polls, pushes, CLOCK);
    private final CloseTimePoll close = new CloseTimePoll(polls, pushes, CLOCK);
    private final RemindTimePoll remind = new RemindTimePoll(polls, pushes, CLOCK);
    private final CancelTimePoll cancel = new CancelTimePoll(polls, pushes, CLOCK);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final DecideTimePoll decide = new DecideTimePoll(
            polls,
            new CreateTeamSchedule(
                    schedules,
                    teams,
                    records,
                    new InMemoryShareLinks(schedules, members),
                    TeamScheduleEvents.NONE,
                    CLOCK),
            pushes,
            CLOCK);
    private final UUID team = teams.team(TEAM_NAME, leader);

    TeamTimePollPushesTest() {
        teams.join(team, creator, TeamMemberRole.MEMBER);
        teams.join(team, amy, TeamMemberRole.MEMBER);
        members.nicknames.put(creator, "민지");
    }

    @Test
    void asksEveryoneButTheCreatorAfterCommit() {
        TimePoll poll = create.create(creator, team, poll());

        assertThat(sent).as("nothing before the commit").isEmpty();

        commit();

        Map<String, String> data =
                Map.of("type", "team_time_poll_asked", "pollId", poll.id().toString(), "teamId", team.toString());
        assertThat(sent)
                .containsExactlyInAnyOrder(
                        new Sent(leader, TEAM_NAME, "민지 님이 ‘회식’에 가능한 시간을 물어봐요.", data),
                        new Sent(amy, TEAM_NAME, "민지 님이 ‘회식’에 가능한 시간을 물어봐요.", data));
    }

    @Test
    void tellsTheCreatorWhenEveryoneHasAnswered() {
        TimePoll poll = create.create(creator, team, poll());
        answer.answer(leader, poll.id(), TimePollReply.nothingWorks());
        commit();
        sent.clear();

        answer.answer(amy, poll.id(), TimePollReply.nothingWorks());
        commit();

        assertThat(sent)
                .containsExactly(new Sent(
                        creator,
                        TEAM_NAME,
                        "‘회식’에 모두 답했어요. 추천 시간을 보고 일정을 확정해 주세요.",
                        Map.of(
                                "type",
                                "team_time_poll_closed",
                                "pollId",
                                poll.id().toString(),
                                "teamId",
                                team.toString())));
    }

    @Test
    void closingNowTellsThoseWhoNeverAnsweredTheyMissedIt() {
        TimePoll poll = create.create(creator, team, poll());
        answer.answer(leader, poll.id(), TimePollReply.nothingWorks());
        commit();
        sent.clear();

        close.close(creator, poll.id());
        commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body)
                .containsExactly(tuple(amy, "‘회식’ 응답이 마감됐어요. 답변이 없어 불참으로 처리됐어요."));
        assertThat(sent.getFirst().data()).containsEntry("type", "team_time_poll_missed");
    }

    @Test
    void remindsWithTheDeadlineInEachRecipientsTimezone() {
        TimePoll poll = create.create(creator, team, poll());
        commit();
        sent.clear();

        remind.remind(creator, poll.id());
        commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body)
                .containsExactlyInAnyOrder(
                        tuple(leader, "‘회식’에 가능한 시간을 골라 주세요. 10월 14일 오후 9시에 마감해요."),
                        tuple(amy, "‘회식’에 가능한 시간을 골라 주세요. 10월 14일 오전 8시에 마감해요."));
        assertThat(sent).extracting(sent -> sent.data().get("type")).containsOnly("team_time_poll_asked");
    }

    @Test
    void decidingTellsEveryoneAskedIncludingThoseNowDeclined() {
        TimePoll poll = create.create(creator, team, poll());
        answer.answer(
                leader, poll.id(), TimePollReply.of(List.of(slot(19, 0), slot(19, 30), slot(20, 0), slot(20, 30))));
        close.close(creator, poll.id());
        commit();
        sent.clear();

        Schedule created = decide.decide(creator, poll.id(), OffsetDateTime.parse("2026-10-15T19:00:00+09:00"), null);
        assertThat(sent).as("nothing before the commit").isEmpty();
        commit();

        Map<String, String> data = Map.of(
                "type", "team_schedule_changed",
                "scheduleId", created.id().toString(),
                "teamId", team.toString(),
                "pollId", poll.id().toString());
        assertThat(sent)
                .containsExactlyInAnyOrder(
                        new Sent(leader, TEAM_NAME, "‘회식’이 10월 15일 오후 7시~9시로 확정됐어요.", data),
                        new Sent(amy, TEAM_NAME, "‘회식’이 10월 15일 오전 6시~8시로 확정됐어요.", data));
    }

    @Test
    void cancelingTellsEveryoneButTheCreator() {
        TimePoll poll = create.create(creator, team, poll());
        commit();
        sent.clear();

        cancel.cancel(creator, poll.id());
        commit();

        assertThat(sent)
                .extracting(Sent::user, Sent::body)
                .containsExactlyInAnyOrder(
                        tuple(leader, "민지 님이 ‘회식’ 일정 조율을 취소했어요."), tuple(amy, "민지 님이 ‘회식’ 일정 조율을 취소했어요."));
        assertThat(sent).extracting(sent -> sent.data().get("type")).containsOnly("team_time_poll_canceled");
    }

    @Test
    void skipsPeopleWhoTurnedTeamNoticesOffAndNeverSendsTwice() {
        teamOff.add(amy);
        TimePoll poll = create.create(creator, team, poll());
        commit();

        pushes.asked(poll, List.of(leader, amy));
        commit();

        assertThat(sent).extracting(Sent::user).containsExactly(leader);
    }

    @Test
    void aRolledBackCreateSendsNothing() {
        create.create(creator, team, poll());

        pending.clear();

        assertThat(sent).isEmpty();
    }

    private void commit() {
        List<Runnable> due = List.copyOf(pending);
        pending.clear();
        due.forEach(Runnable::run);
    }

    private static TimePollCell slot(int hour, int minute) {
        return TimePollCell.slot(LocalDate.of(2026, 10, 15)
                .atTime(hour, minute)
                .atZone(ZoneId.of("Asia/Seoul"))
                .toInstant());
    }

    private static NewTimePoll poll() {
        LocalDate day = LocalDate.of(2026, 10, 15);
        return new NewTimePoll(
                "회식",
                TeamCategoryType.PLAIN,
                TeamAudience.ALL,
                List.of(),
                null,
                TimePollUnit.TIME,
                TimePollDateMode.DATES,
                List.of(day),
                null,
                null,
                LocalTime.of(18, 0),
                LocalTime.of(22, 0),
                120,
                null,
                null,
                "Asia/Seoul",
                null,
                null,
                List.of(),
                TimePollReply.nothingWorks());
    }

    private SendPushNotification sender() {
        InMemoryActiveUsers active = new InMemoryActiveUsers();
        List.of(leader, creator, amy).forEach(active::with);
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
