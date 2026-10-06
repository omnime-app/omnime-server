package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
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
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.poll.CreateTimePoll;
import com.jaeychoi.omnime.domain.schedule.team.poll.InMemoryTimePolls;
import com.jaeychoi.omnime.domain.schedule.team.poll.NewTimePoll;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePoll;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollDateMode;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.team.poll.TimePollUnit;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.support.common.AfterCommit;

/** 시간 투표 알림 — 만들기가 실제로 부르는 길로 일으켜, 화면 문구 그대로, 만든 사람 빼고, 커밋된 뒤에만, 한 번만 보내는지 본다. */
class TeamTimePollPushesTest {

    private static final Instant NOW = Instant.parse("2026-10-06T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);
    private static final String TEAM_NAME = "Omnime 프로젝트팀";

    private final UUID leader = UUID.randomUUID();
    private final UUID creator = UUID.randomUUID();
    private final UUID amy = UUID.randomUUID();

    private final List<Sent> sent = new ArrayList<>();
    private final Set<UUID> teamOff = new HashSet<>();
    private final List<Runnable> pending = new ArrayList<>();
    private final AfterCommit afterCommit = pending::add;
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(new InMemoryScheduleRepository());
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final TeamTimePollPushes pushes = new TeamTimePollPushes(sender(), members, teams, afterCommit);
    private final CreateTimePoll create = new CreateTimePoll(new InMemoryTimePolls(), teams, pushes, CLOCK);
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
                        new Sent(leader, TEAM_NAME, "민지 님이 ‘회식’의 되는 시간을 물어요", data),
                        new Sent(amy, TEAM_NAME, "민지 님이 ‘회식’의 되는 시간을 물어요", data));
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
