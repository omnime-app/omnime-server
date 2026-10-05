package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashMap;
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
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.team.EndPolicy;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamMember;
import com.jaeychoi.omnime.domain.team.TeamStatus;
import com.jaeychoi.omnime.domain.team.TeamVisibility;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.user.account.Nickname;
import com.jaeychoi.omnime.domain.user.account.User;
import com.jaeychoi.omnime.domain.user.auth.usecase.InMemoryUsers;
import com.jaeychoi.omnime.support.common.AfterCommit;

/** 모임 알림 — 화면 문서의 문구 그대로, 받을 사람에게만, 커밋된 뒤에만, "모임" 알림을 끈 사람에게는 보내지 않는다. */
class TeamPushesTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");

    private final UUID owner = UUID.randomUUID();
    private final UUID haneul = UUID.randomUUID();
    private final UUID minsu = UUID.randomUUID();

    private final List<Sent> sent = new ArrayList<>();
    private final Set<UUID> teamOff = new HashSet<>();
    private final Commit commit = new Commit();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(new InMemoryScheduleRepository());
    private final InMemoryUsers users = new InMemoryUsers();
    private final Map<UUID, TeamAllowance> limits = new HashMap<>();
    private final TeamPushes pushes = new TeamPushes(
            sender(), members, users, userId -> limits.getOrDefault(userId, new TeamAllowance(5, 10)), commit);
    private final Team team = team("Omnime 프로젝트팀", null, null);

    @Test
    void tellsTheOwnerWhoAskedToJoinAndWhoJoinedByNickname() {
        members.nicknames.put(haneul, "하늘");

        pushes.joinRequested(team, owner, request(haneul));
        pushes.memberJoined(team, owner, new TeamMember(team.id(), minsu, null, NOW, 1));
        commit.commit();

        assertThat(sent)
                .containsExactly(
                        new Sent(
                                owner,
                                "Omnime 프로젝트팀",
                                "하늘 님이 「Omnime 프로젝트팀」 가입을 신청했어요",
                                withTeam("team_join_requested")),
                        new Sent(
                                owner,
                                "Omnime 프로젝트팀",
                                TeamPushes.UNKNOWN_NAME + " 님이 「Omnime 프로젝트팀」에 참여했어요",
                                withTeam("team_member_joined")));
    }

    @Test
    void tellsTheRequesterTheDecision() {
        pushes.joinApproved(team, request(haneul));
        pushes.joinDeclined(team, request(minsu));
        commit.commit();

        assertThat(sent)
                .containsExactly(
                        new Sent(haneul, "Omnime 프로젝트팀", "「Omnime 프로젝트팀」 가입이 승인됐어요", withTeam("team_join_approved")),
                        new Sent(minsu, "Omnime 프로젝트팀", "「Omnime 프로젝트팀」 가입 신청이 거절됐어요", withTeam("team_join_declined")));
    }

    /** 내보내진 사람은 그 모임에 더는 들어갈 수 없다 — 누르면 갈 모임 id를 싣지 않는다. */
    @Test
    void tellsTheKickedMemberWithoutATeamToOpenAndTheNewOwnerWithOne() {
        pushes.memberRemoved(team, haneul, NOW);
        pushes.ownerChanged(team, minsu, NOW);
        commit.commit();

        assertThat(sent)
                .containsExactly(
                        new Sent(
                                haneul,
                                "Omnime 프로젝트팀",
                                "「Omnime 프로젝트팀」에서 내보내졌어요. 모임 일정도 캘린더에서 삭제됐어요",
                                Map.of("type", "team_member_removed")),
                        new Sent(minsu, "Omnime 프로젝트팀", "「Omnime 프로젝트팀」의 새 모임장이 됐어요", withTeam("team_owner_changed")));
    }

    /** 삭제한 모임장 자신은 받지 않는다. 이름 뒤의 이/가는 받침에 맞춘다. */
    @Test
    void tellsEveryMemberButTheOwnerWhenDeletedAndMatchesTheParticle() {
        Team trip = team("제주 여행 모임", null, null);
        Team study = team("스터디", null, null);

        pushes.deleted(trip, owner, List.of(owner, haneul, minsu));
        pushes.restored(study, owner, List.of(owner, haneul));
        commit.commit();

        assertThat(sent)
                .containsExactly(
                        new Sent(
                                haneul,
                                "제주 여행 모임",
                                "「제주 여행 모임」이 삭제됐어요. 모임 일정도 캘린더에서 삭제됐어요",
                                Map.of("type", "team_deleted")),
                        new Sent(
                                minsu,
                                "제주 여행 모임",
                                "「제주 여행 모임」이 삭제됐어요. 모임 일정도 캘린더에서 삭제됐어요",
                                Map.of("type", "team_deleted")),
                        new Sent(
                                haneul,
                                "스터디",
                                "「스터디」가 다시 활성화됐어요",
                                Map.of(
                                        "type",
                                        "team_restored",
                                        "teamId",
                                        study.id().toString())));
    }

    /** "5개"는 그 사람의 실제 한도다. */
    @Test
    void tellsTheExcludedTheirOwnTeamLimit() {
        limits.put(minsu, new TeamAllowance(3, 10));

        pushes.restoreExcluded(team, List.of(haneul, minsu));
        commit.commit();

        assertThat(sent)
                .extracting(Sent::body)
                .containsExactly(
                        "「Omnime 프로젝트팀」이 다시 활성화됐지만, 참여 중인 모임이 5개라 다시 참여하지 못했어요",
                        "「Omnime 프로젝트팀」이 다시 활성화됐지만, 참여 중인 모임이 3개라 다시 참여하지 못했어요");
        assertThat(sent).extracting(Sent::data).containsOnly(Map.of("type", "team_restore_excluded"));
    }

    /** 끝나는 날은 받는 사람의 시간대로 읽는다 — UTC로는 29일이어도 서울에서는 30일이다. */
    @Test
    void tellsEveryoneTheEndDateInTheirOwnTimezoneAndWhatHappensAfter() {
        users.save(new User(haneul, Nickname.of("하늘"), ZoneId.of("Asia/Seoul")));
        users.save(new User(minsu, Nickname.of("민수"), ZoneId.of("America/Los_Angeles")));
        Instant endsAt = Instant.parse("2026-11-29T16:00:00Z");

        pushes.ending(team("제주 여행 모임", endsAt, EndPolicy.ARCHIVE), List.of(haneul, minsu));
        pushes.ending(team("스터디", endsAt, EndPolicy.DELETE), List.of(haneul));
        commit.commit();

        assertThat(sent)
                .extracting(Sent::body)
                .containsExactly(
                        "「제주 여행 모임」이 11월 30일에 종료돼요. 이후에는 보기만 할 수 있어요",
                        "「제주 여행 모임」이 11월 29일에 종료돼요. 이후에는 보기만 할 수 있어요",
                        "「스터디」가 11월 30일에 종료돼요. 이후 모임과 일정이 삭제돼요");
        assertThat(sent.getFirst().data()).containsEntry("type", "team_ending");
    }

    /** 커밋되기 전에는 아무것도 나가지 않는다 — 되돌아간 거절이 알림으로 새면 안 된다. */
    @Test
    void sendsNothingUntilTheTransactionCommits() {
        pushes.joinDeclined(team, request(haneul));
        pushes.memberRemoved(team, minsu, NOW);

        assertThat(sent).isEmpty();

        commit.rollback();

        assertThat(sent).isEmpty();
    }

    /** "모임" 알림을 끈 사람에게는 가지 않고, 다른 사람의 알림은 그대로 간다. 같은 일은 한 번만 간다. */
    @Test
    void honoursTheTeamSwitchAndSendsTheSameNoticeOnce() {
        teamOff.add(haneul);

        pushes.deleted(team, owner, List.of(owner, haneul, minsu));
        pushes.deleted(team, owner, List.of(owner, haneul, minsu));
        commit.commit();

        assertThat(sent).extracting(Sent::user).containsExactly(minsu);
    }

    private SendPushNotification sender() {
        InMemoryActiveUsers active = new InMemoryActiveUsers();
        List.of(owner, haneul, minsu).forEach(active::with);
        return new SendPushNotification(
                active,
                (userId, category) -> category == NotificationCategory.TEAM && !teamOff.contains(userId),
                new Ledger(),
                (userId, notification) -> {
                    sent.add(Sent.of(userId, notification));
                    return PushDelivery.NONE;
                },
                Clock.fixed(NOW, ZoneOffset.UTC));
    }

    private Map<String, String> withTeam(String type) {
        return Map.of("type", type, "teamId", team.id().toString());
    }

    private TeamJoinRequest request(UUID requester) {
        return TeamJoinRequest.pending(team.id(), requester, 1, NOW);
    }

    private static Team team(String name, Instant endsAt, EndPolicy endPolicy) {
        return new Team(
                UUID.randomUUID(),
                name,
                null,
                null,
                "#FF8A00",
                TeamVisibility.PRIVATE,
                JoinPolicy.APPROVAL,
                endsAt,
                endPolicy,
                TeamStatus.PENDING_DELETE,
                null,
                NOW,
                NOW.plusSeconds(7 * 86400),
                NOW,
                NOW,
                1);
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
            pending.forEach(Runnable::run);
            pending.clear();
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
