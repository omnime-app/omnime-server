package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.manage.RestoredTeam;
import com.jaeychoi.omnime.domain.team.manage.TeamNotRestorableException;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 되살리기의 경계값 — 7일 창의 끝과, 되살릴 때 멤버·모임장의 모임 수.
 *
 * <p>창의 끝은 {@code purgeAt}<b>에 닿는 순간</b> 닫힌다. 완전 삭제 작업이 {@code purge_at ≤ 지금}에 지우므로(설계 7절) 같은 순간에
 * 되살리기가 열려 있으면 둘이 같은 모임을 두고 다툰다.
 *
 * <p>모임 수는 <b>이 모임을 빼고</b> 센다(삭제 대기는 세지 않으니 저절로 빠진다). 4개면 돌아와 5개가 되고, 5개면 빠진다. 모임장은 뺄 수
 * 없으니 5개면 되살리기 자체를 막는다.
 */
class TeamRestoreBoundaryTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID member = UUID.randomUUID();

    @Test
    void restoresOneSecondBeforeThePurgeInstant() {
        Team deleted = deletedTeam();
        moveTo(deleted.purgeAt().minusSeconds(1));

        assertThat(world.restore.restore(owner, deleted.id()).team().status()).isEqualTo(TeamStatus.ACTIVE);
    }

    /** 삭제 요청 + 7일에 닿는 순간 되살릴 수 없다 — 같은 순간 완전 삭제 대상이 된다. */
    @Test
    void refusesToRestoreAtTheExactPurgeInstantWhichIsAlsoWhenPurgingStarts() {
        Team deleted = deletedTeam();
        assertThat(deleted.purgeAt()).isEqualTo(deleted.deleteRequestedAt().plus(Duration.ofDays(7)));
        moveTo(deleted.purgeAt());

        assertThatThrownBy(() -> world.restore.restore(owner, deleted.id()))
                .isInstanceOf(TeamNotRestorableException.class);
        assertThat(world.teams.team(deleted.id()).purgeDueAt(world.clock.instant()))
                .as("되살리기가 닫히는 순간과 완전 삭제가 열리는 순간이 같다 — 틈도 겹침도 없다")
                .isTrue();
    }

    @Test
    void refusesToRestoreOneSecondAfterThePurgeInstant() {
        Team deleted = deletedTeam();
        moveTo(deleted.purgeAt().plusSeconds(1));

        assertThatThrownBy(() -> world.restore.restore(owner, deleted.id()))
                .isInstanceOf(TeamNotRestorableException.class);
    }

    /** 이 모임을 빼고 4개인 멤버은 돌아와 5개가 된다. */
    @Test
    void bringsBackAMemberWhoHasFourOtherTeams() {
        Team deleted = deletedTeam();
        ownTeams(member, 4);

        RestoredTeam restored = world.restore.restore(owner, deleted.id());

        assertThat(restored.excludedMemberIds()).isEmpty();
        assertThat(world.teams.read(deleted.id()).orElseThrow().roleOf(member)).contains(TeamRole.MEMBER);
        assertThat(world.teams.teamCountOf(member)).isEqualTo(5);
    }

    /** 이 모임을 빼고 5개인 멤버은 빠진다. 돌아오면 6개가 된다. */
    @Test
    void leavesOutAMemberWhoHasFiveOtherTeams() {
        Team deleted = deletedTeam();
        ownTeams(member, 5);

        RestoredTeam restored = world.restore.restore(owner, deleted.id());

        assertThat(restored.excludedMemberIds()).containsExactly(member);
        assertThat(world.teams.read(deleted.id()).orElseThrow().roleOf(member)).isEmpty();
        assertThat(world.teams.teamCountOf(member)).isEqualTo(5);
        assertThat(world.teams.denial(deleted.id(), member, 1))
                .as("빠진 멤버은 못 들어오는 사람으로 적지 않는다")
                .isEmpty();
    }

    /** 기다리는 신청도 모임 수다 — 3개 + 신청 1 = 4면 돌아오고, 4개 + 신청 1 = 5면 빠진다. */
    @Test
    void countsTheMembersPendingRequestsWhenDecidingWhoComesBack() {
        UUID other = UUID.randomUUID();
        Team first = deletedTeam();
        ownTeams(member, 3);
        UUID applied = world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(member, applied);

        assertThat(world.restore.restore(owner, first.id()).excludedMemberIds()).isEmpty();

        world.joinWithToken(other, first.id());
        world.delete.delete(owner, first.id());
        ownTeams(other, 4);
        UUID appliedByOther =
                world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(other, appliedByOther);

        assertThat(world.restore.restore(owner, first.id()).excludedMemberIds()).containsExactly(other);
    }

    @Test
    void letsAnOwnerWithFourOtherTeamsRestore() {
        Team deleted = deletedTeam();
        ownTeams(owner, 4);

        world.restore.restore(owner, deleted.id());

        assertThat(world.teams.teamCountOf(owner)).isEqualTo(5);
    }

    /** 모임장은 뺄 수 없으니 5개면 되살리기를 막는다. 아무것도 바뀌지 않는다. */
    @Test
    void refusesAnOwnerWithFiveOtherTeams() {
        Team deleted = deletedTeam();
        ownTeams(owner, 5);

        assertThatThrownBy(() -> world.restore.restore(owner, deleted.id()))
                .isInstanceOfSatisfying(PlanLimitExceededException.class, failure -> assertThat(failure.limit())
                        .isEqualTo(PlanLimit.TEAM_LIMIT));
        assertThat(world.teams.team(deleted.id()).status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(world.teams.read(deleted.id()).orElseThrow().roleOf(member)).contains(TeamRole.MEMBER);
    }

    /** 모임장과 멤버 한 명이 있는 진행 중인 모임을 삭제 대기로 보낸다. */
    private Team deletedTeam() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(member, team);
        return world.delete.delete(owner, team);
    }

    private void ownTeams(UUID userId, int count) {
        for (int i = 0; i < count; i++) {
            world.team(userId, JoinPolicy.AUTO);
        }
    }

    private void moveTo(Instant target) {
        world.clock.advance(Duration.between(world.clock.instant(), target));
    }
}
