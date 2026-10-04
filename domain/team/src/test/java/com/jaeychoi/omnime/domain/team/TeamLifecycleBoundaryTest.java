package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 시간이 모임을 움직이는 세 자리의 경계값(설계 7절).
 *
 * <ul>
 *   <li>곧 끝남 알림: {@code ends_at − 3일 ≤ 지금 < ends_at}. 3일 전 그 순간부터 알리고, 끝나는 날에 닿으면 알리지 않는다.
 *   <li>끝나는 날: {@code ends_at ≤ 지금}. 그 순간 끝난다. 1밀리초 전에는 아직이다.
 *   <li>완전 삭제: {@code purge_at ≤ 지금}. 그 순간 지운다.
 * </ul>
 *
 * <p>세 자리가 모두 "그 순간을 포함"이라 알림과 끝남 사이, 끝남과 완전 삭제 사이에 틈도 겹침도 없다.
 */
class TeamLifecycleBoundaryTest {

    private static final Duration LEAD = Duration.ofDays(3);
    private static final Duration TEN_DAYS = Duration.ofDays(10);

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();

    @Test
    void sendsNoNoticeOneSecondBeforeTheThreeDayMark() {
        Team team = endingTeam(EndPolicy.ARCHIVE, TEN_DAYS);
        moveTo(team.endsAt().minus(LEAD).minusSeconds(1));

        assertThat(world.lifecycle.noticeEnding(100)).isZero();
        assertThat(world.events.events()).isEmpty();
    }

    /** 3일 전 바로 그 순간에 알린다 — 설계의 {@code ends_at − 3일 ≤ 지금}. */
    @Test
    void sendsTheNoticeAtExactlyThreeDaysBeforeTheEnd() {
        Team team = endingTeam(EndPolicy.ARCHIVE, TEN_DAYS);
        moveTo(team.endsAt().minus(LEAD));

        assertThat(world.lifecycle.noticeEnding(100)).isEqualTo(1);
        assertThat(world.events.events()).containsExactly("ending:" + owner);
    }

    @Test
    void sendsTheNoticeOnceAndNothingOnTheNextPassForTheSameEndDate() {
        Team team = endingTeam(EndPolicy.ARCHIVE, TEN_DAYS);
        moveTo(team.endsAt().minus(Duration.ofDays(1)));

        assertThat(world.lifecycle.noticeEnding(100)).isEqualTo(1);
        world.clock.advance(Duration.ofMinutes(5));
        assertThat(world.lifecycle.noticeEnding(100)).isZero();
        assertThat(world.events.events()).hasSize(1);
    }

    /** 알린 뒤 끝나는 날을 3일 안의 다른 날로 옮기면 다시 알린다. 바뀐 날을 모르면 사용자는 옛날짜를 믿는다. */
    @Test
    void sendsAgainWhenTheEndDateMovesWithinTheWindow() {
        Team team = endingTeam(EndPolicy.ARCHIVE, TEN_DAYS);
        moveTo(team.endsAt().minus(Duration.ofDays(2)));
        world.lifecycle.noticeEnding(100);
        Team current = world.teams.team(team.id());

        world.edit.edit(
                owner, team.id(), current.version(), draft(current.endsAt().plusSeconds(1), EndPolicy.ARCHIVE), false);

        assertThat(world.lifecycle.noticeEnding(100)).isEqualTo(1);
        assertThat(world.events.events()).hasSize(2);
    }

    /** 끝나는 날에 닿은 모임에는 알리지 않는다 — 그건 끝나는 날 작업의 몫이다. */
    @Test
    void sendsNoNoticeAtTheExactEndInstantAndEndsTheTeamInstead() {
        Team team = endingTeam(EndPolicy.ARCHIVE, TEN_DAYS);
        moveTo(team.endsAt());

        assertThat(world.lifecycle.noticeEnding(100)).isZero();
        assertThat(world.lifecycle.endDue(100)).isEqualTo(1);
        assertThat(world.teams.team(team.id()).status()).isEqualTo(TeamStatus.ARCHIVED);
        assertThat(world.events.events()).as("끝나는 날에는 따로 알리지 않는다").isEmpty();
    }

    /** 3일보다 가깝게 끝나는 모임은 만든 뒤 첫 회차에 바로 알린다(고정). */
    @Test
    void noticesATeamCreatedWithLessThanThreeDaysLeftOnTheFirstPass() {
        endingTeam(EndPolicy.ARCHIVE, Duration.ofDays(1));

        assertThat(world.lifecycle.noticeEnding(100)).isEqualTo(1);
    }

    @Test
    void doesNotEndOneMillisecondBeforeTheEndDate() {
        Team team = endingTeam(EndPolicy.ARCHIVE, TEN_DAYS);
        moveTo(team.endsAt().minusMillis(1));

        assertThat(world.lifecycle.endDue(100)).isZero();
        assertThat(world.teams.team(team.id()).status()).isEqualTo(TeamStatus.ACTIVE);
    }

    /** 끝나면이 삭제인 모임은 끝나는 날 그 순간 삭제 대기가 되고, 그로부터 7일 뒤 그 순간 완전 삭제된다. */
    @Test
    void endsIntoPendingDeleteAtTheEndInstantAndPurgesAtExactlySevenDaysLater() {
        Team team = endingTeam(EndPolicy.DELETE, TEN_DAYS);
        moveTo(team.endsAt());
        assertThat(world.lifecycle.endDue(100)).isEqualTo(1);
        Team pending = world.teams.team(team.id());
        assertThat(pending.status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(pending.purgeAt()).isEqualTo(team.endsAt().plus(Team.RESTORE_WINDOW));

        moveTo(pending.purgeAt().minusMillis(1));
        assertThat(world.lifecycle.purgeDue(100)).as("1밀리초 전에는 지우지 않는다").isZero();
        assertThat(world.teams.read(team.id())).isPresent();

        moveTo(pending.purgeAt());
        assertThat(world.lifecycle.purgeDue(100)).isEqualTo(1);
        assertThat(world.teams.read(team.id())).isEmpty();
    }

    /**
     * 끝나는 날 전에 삭제했다가 끝나는 날이 지난 뒤 되살리면 진행 중으로 돌아왔다가 다음 회차에 바로 끝난다(고정). 곧 끝남 알림은 끝나는
     * 날이 이미 지나 가지 않는다 — 되살린 멤버들은 알림 없이 끝남을 본다.
     */
    @Test
    void restoringPastTheEndDateRevivesTheTeamOnlyUntilTheNextEndPass() {
        Team team = endingTeam(EndPolicy.ARCHIVE, TEN_DAYS);
        moveTo(team.endsAt().minus(Duration.ofDays(5)));
        world.delete.delete(owner, team.id());
        moveTo(team.endsAt().plus(Duration.ofDays(1)));

        assertThat(world.restore.restore(owner, team.id()).team().status()).isEqualTo(TeamStatus.ACTIVE);
        assertThat(world.lifecycle.noticeEnding(100)).isZero();
        assertThat(world.lifecycle.endDue(100)).isEqualTo(1);
        assertThat(world.teams.team(team.id()).status()).isEqualTo(TeamStatus.ARCHIVED);
    }

    private Team endingTeam(EndPolicy policy, Duration until) {
        return world.create
                .create(owner, draft(world.clock.instant().plus(until), policy))
                .team();
    }

    private static TeamDraft draft(Instant endsAt, EndPolicy policy) {
        return new TeamDraft("제주 여행", null, null, "#FF8A00", null, JoinPolicy.AUTO, endsAt, policy);
    }

    private void moveTo(Instant target) {
        world.clock.advance(Duration.between(world.clock.instant(), target));
    }
}
