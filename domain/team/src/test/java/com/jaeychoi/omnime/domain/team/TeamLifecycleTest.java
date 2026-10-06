package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.lifecycle.AdvanceTeamLifecycle;
import com.jaeychoi.omnime.domain.team.schedule.LeaveOutlook;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleHandover;
import com.jaeychoi.omnime.domain.team.schedule.ScheduleManagers;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.schedule.TeamSchedules;
import com.jaeychoi.omnime.domain.team.schedule.UpcomingTeamSchedule;

/** 시간이 모임을 움직이는 세 가지 일 — 곧 끝남 알림, 끝나는 날, 완전 삭제. 시계는 시험이 쥔다. */
class TeamLifecycleTest {

    private static final Duration TEN_DAYS = Duration.ofDays(10);

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    @Test
    void sendsTheEndingNoticeOncePerEndDateAndAgainAfterTheEndDateMoves() {
        UUID team = endingTeam(EndPolicy.ARCHIVE);
        world.joinWithToken(member, team);
        world.events.clear();
        world.clock.advance(TEN_DAYS.minus(Duration.ofDays(3)).minus(Duration.ofMinutes(2)));

        assertThat(world.lifecycle.noticeEnding(100)).as("3일 전이 되기 전에는 알리지 않는다").isZero();
        world.clock.advance(Duration.ofMinutes(1));
        assertThat(world.lifecycle.noticeEnding(100)).isEqualTo(1);
        assertThat(world.lifecycle.noticeEnding(100)).as("같은 끝나는 날로는 한 번만").isZero();
        world.clock.advance(Duration.ofDays(1));
        assertThat(world.lifecycle.noticeEnding(100)).isZero();
        assertThat(world.events.events()).containsExactly("ending:" + owner + "," + member);

        Team current = world.teams.team(team);
        world.edit.edit(
                owner,
                team,
                current.version(),
                draft(current.endsAt().plus(Duration.ofDays(5)), EndPolicy.ARCHIVE, JoinPolicy.AUTO),
                false);
        world.events.clear();
        assertThat(world.lifecycle.noticeEnding(100)).as("끝나는 날이 3일 밖으로 밀렸다").isZero();
        world.clock.advance(Duration.ofDays(5));

        assertThat(world.lifecycle.noticeEnding(100)).as("바뀐 끝나는 날로 다시 간다").isEqualTo(1);
        assertThat(world.events.events()).containsExactly("ending:" + owner + "," + member);
    }

    @Test
    void doesNotSendTheEndingNoticeOnceTheEndDateHasPassed() {
        UUID team = endingTeam(EndPolicy.ARCHIVE);
        world.clock.advance(TEN_DAYS);

        assertThat(world.lifecycle.noticeEnding(100)).isZero();
        assertThat(world.events.events()).isEmpty();
        assertThat(world.teams.team(team).status()).isEqualTo(TeamStatus.ACTIVE);
    }

    @Test
    void archivesOnTheEndDateAndDeclinesTheWaitingRequests() {
        UUID team = endingTeam(EndPolicy.ARCHIVE, JoinPolicy.APPROVAL);
        UUID applicant = UUID.randomUUID();
        world.joinWithToken(applicant, team);
        world.events.clear();
        world.clock.advance(TEN_DAYS);

        assertThat(world.lifecycle.endDue(100)).isEqualTo(1);

        Team archived = world.teams.team(team);
        assertThat(archived.status()).isEqualTo(TeamStatus.ARCHIVED);
        assertThat(archived.archivedAt()).isEqualTo(world.clock.instant());
        assertThat(archived.purgeAt()).isNull();
        assertThat(world.teams.requests(team)).extracting(r -> r.status()).containsExactly(JoinRequestStatus.DECLINED);
        assertThat(world.events.events()).containsExactly("joinDeclined:" + applicant);
        assertThat(world.schedules.calls())
                .as("끝남은 보기만 하는 상태라 일정을 빼지 않고, 끝났다고만 알린다(일정 조율을 그만둔다)")
                .containsExactly("archived:" + team);
        assertThat(world.lifecycle.endDue(100)).isZero();
    }

    @Test
    void sendsTheTeamToPendingDeleteOnTheEndDateWithoutADeletedPush() {
        UUID team = endingTeam(EndPolicy.DELETE, JoinPolicy.APPROVAL);
        world.accept.accept(owner, team, world.joinWithToken(member, team).requestId());
        UUID applicant = UUID.randomUUID();
        world.joinWithToken(applicant, team);
        world.events.clear();
        world.clock.advance(TEN_DAYS);

        assertThat(world.lifecycle.endDue(100)).isEqualTo(1);

        Team deleted = world.teams.team(team);
        assertThat(deleted.status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(deleted.deleteRequestedAt()).isEqualTo(world.clock.instant());
        assertThat(deleted.purgeAt()).isEqualTo(world.clock.instant().plus(Duration.ofDays(7)));
        assertThat(world.teams.requests(team))
                .extracting(r -> r.status())
                .containsExactly(JoinRequestStatus.ACCEPTED, JoinRequestStatus.DECLINED);
        assertThat(world.schedules.calls()).containsExactly("hide:" + team);
        assertThat(world.events.events())
                .as("3일 전 알림으로 충분하다 — 저절로 삭제될 때는 삭제 알림을 보내지 않는다")
                .containsExactly("joinDeclined:" + applicant);
        assertThat(world.teams.members(team)).as("되살릴 수 있게 멤버 줄은 남는다").hasSize(2);
    }

    @Test
    void purgesTheSchedulesBeforeTheTeamRowOnceSevenDaysHavePassed() {
        OrderedSchedules schedules = new OrderedSchedules(world.teams);
        AdvanceTeamLifecycle lifecycle = lifecycleWith(schedules);
        UUID team = endingTeam(EndPolicy.DELETE);
        world.joinWithToken(member, team);
        world.clock.advance(TEN_DAYS);
        lifecycle.endDue(100);
        world.clock.advance(Duration.ofDays(7).minusSeconds(1));

        assertThat(lifecycle.purgeDue(100)).as("7일 안에는 되살릴 수 있다").isZero();
        world.clock.advance(Duration.ofSeconds(1));
        assertThat(lifecycle.purgeDue(100)).isEqualTo(1);

        assertThat(schedules.calls).containsExactly("hide:" + team + ":present", "purge:" + team + ":present");
        assertThat(world.teams.team(team)).isNull();
        assertThat(world.teams.members(team)).isEmpty();
        assertThat(world.teams.read(team)).isEmpty();
        assertThat(world.teams.teamCountOf(member)).isZero();
    }

    @Test
    void skipsATeamWhoseStateChangedBetweenFindingAndLocking() {
        UUID team = endingTeam(EndPolicy.DELETE);
        world.clock.advance(TEN_DAYS);
        world.teams.beforeNextLock(() -> world.teams.put(
                withEndsAt(world.teams.team(team), world.clock.instant().plus(TEN_DAYS))));

        assertThat(world.lifecycle.endDue(100)).isZero();

        assertThat(world.teams.team(team).status()).isEqualTo(TeamStatus.ACTIVE);
        assertThat(world.schedules.calls()).isEmpty();
    }

    @Test
    void keepsGoingWhenOneTeamFails() {
        OrderedSchedules schedules = new OrderedSchedules(world.teams);
        AdvanceTeamLifecycle lifecycle = lifecycleWith(schedules);
        UUID failing = endingTeam(EndPolicy.DELETE, JoinPolicy.APPROVAL);
        UUID fine = endingTeam(EndPolicy.DELETE);
        UUID applicant = UUID.randomUUID();
        world.joinWithToken(applicant, failing);
        schedules.failing.add(failing);
        world.clock.advance(TEN_DAYS.plus(Duration.ofMinutes(5)));

        assertThat(lifecycle.endDue(100)).isEqualTo(1);

        assertThat(world.teams.team(failing).status()).as("실패한 모임은 통째로 되돌아간다").isEqualTo(TeamStatus.ACTIVE);
        assertThat(world.teams.requests(failing))
                .extracting(r -> r.status())
                .containsExactly(JoinRequestStatus.PENDING);
        assertThat(world.teams.team(fine).status()).isEqualTo(TeamStatus.PENDING_DELETE);
    }

    @Test
    void handlesNoMoreThanTheBatchPerPass() {
        endingTeam(EndPolicy.ARCHIVE);
        endingTeam(EndPolicy.ARCHIVE);
        endingTeam(EndPolicy.ARCHIVE);
        world.clock.advance(TEN_DAYS);

        assertThat(world.lifecycle.endDue(2)).isEqualTo(2);
        assertThat(world.lifecycle.endDue(2)).isEqualTo(1);
    }

    /** 바로 들어오는 모임. */
    private UUID endingTeam(EndPolicy policy) {
        return endingTeam(policy, JoinPolicy.AUTO);
    }

    private UUID endingTeam(EndPolicy policy, JoinPolicy joinPolicy) {
        world.clock.advance(Duration.ofSeconds(1));
        return world.create
                .create(owner, draft(world.clock.instant().plus(TEN_DAYS), policy, joinPolicy))
                .team()
                .id();
    }

    private static TeamDraft draft(Instant endsAt, EndPolicy policy, JoinPolicy joinPolicy) {
        return new TeamDraft("제주 여행", null, null, "#FF8A00", null, joinPolicy, endsAt, policy);
    }

    private AdvanceTeamLifecycle lifecycleWith(TeamSchedules schedules) {
        return new AdvanceTeamLifecycle(
                world.teams, schedules, world.events, world.integrations, Duration.ofDays(3), world.clock);
    }

    private static Team withEndsAt(Team team, Instant endsAt) {
        return new Team(
                team.id(),
                team.name(),
                team.description(),
                team.imageAssetId(),
                team.color(),
                team.visibility(),
                team.joinPolicy(),
                endsAt,
                team.endPolicy(),
                team.status(),
                team.archivedAt(),
                team.deleteRequestedAt(),
                team.purgeAt(),
                team.createdAt(),
                team.updatedAt(),
                team.version() + 1);
    }

    /** 부를 때 모임 행이 아직 있었는지 함께 적는다. 고른 모임에서는 숨기기가 실패한다. */
    private static final class OrderedSchedules implements TeamSchedules {

        private final InMemoryTeams teams;
        private final List<String> calls = new ArrayList<>();
        private final Set<UUID> failing = new HashSet<>();

        OrderedSchedules(InMemoryTeams teams) {
            this.teams = teams;
        }

        @Override
        public List<UpcomingTeamSchedule> upcomingOf(UUID teamId) {
            return List.of();
        }

        @Override
        public Optional<Instant> latestUpcomingEndOf(UUID teamId) {
            return Optional.empty();
        }

        @Override
        public List<ScheduleHandover> handoverNeededBy(UUID teamId, UUID userId) {
            return List.of();
        }

        @Override
        public LeaveOutlook leaveOutlookOf(UUID teamId, UUID userId) {
            return LeaveOutlook.none();
        }

        @Override
        public Map<UUID, TeamScheduleGlance> summariesFor(UUID userId, Set<UUID> teamIds) {
            return Map.of();
        }

        @Override
        public Map<UUID, Integer> openUpcomingCountsOf(Set<UUID> teamIds) {
            return Map.of();
        }

        @Override
        public void detach(UUID teamId, UUID userId, ScheduleManagers managers) {}

        @Override
        public void hide(UUID teamId) {
            if (failing.contains(teamId)) {
                throw new IllegalStateException("schedules are unavailable");
            }
            record("hide", teamId);
        }

        @Override
        public void unhide(UUID teamId) {
            record("unhide", teamId);
        }

        @Override
        public void purge(UUID teamId) {
            record("purge", teamId);
        }

        @Override
        public void memberJoined(UUID teamId, UUID userId) {}

        @Override
        public void archived(UUID teamId) {
            record("archived", teamId);
        }

        private void record(String what, UUID teamId) {
            calls.add(what + ":" + teamId + ":" + (teams.team(teamId) == null ? "gone" : "present"));
        }
    }
}
