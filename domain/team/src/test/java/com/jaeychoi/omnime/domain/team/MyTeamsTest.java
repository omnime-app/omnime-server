package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.schedule.NextTeamSchedule;
import com.jaeychoi.omnime.domain.team.schedule.TeamScheduleGlance;
import com.jaeychoi.omnime.domain.team.view.MyTeams;
import com.jaeychoi.omnime.domain.team.view.TeamDetail;

class MyTeamsTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();

    @Test
    void listsMyTeamsAndMyPendingRequestsWithTheCountTheLimitUses() {
        UUID hiking = world.team(owner, JoinPolicy.AUTO).team().id();
        UUID study = world.team(owner, JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, hiking);
        UUID request = world.joinWithToken(me, study).requestId();
        world.schedules.openUpcoming(study, 4);

        MyTeams mine = world.mine.list(me);

        assertThat(mine.teams()).extracting(detail -> detail.team().id()).containsExactly(hiking);
        assertThat(mine.teams().getFirst().myRole()).isEqualTo(TeamRole.MEMBER);
        assertThat(mine.teams().getFirst().memberCount()).isEqualTo(2);
        assertThat(mine.teams().getFirst().pendingRequestCount())
                .as("멤버에게는 가입 신청 수가 보이지 않는다")
                .isZero();
        assertThat(mine.requests()).singleElement().satisfies(pending -> {
            assertThat(pending.request().id()).isEqualTo(request);
            assertThat(pending.team().team().id()).isEqualTo(study);
            assertThat(pending.team().ownerId()).isEqualTo(owner);
            assertThat(pending.team().memberCount()).as("가입 신청은 멤버 수에 들지 않는다").isEqualTo(1);
            assertThat(pending.upcomingCount()).isEqualTo(4);
        });
        assertThat(world.schedules.openUpcomingCalls()).containsExactly(Set.of(study));
        assertThat(mine.used()).isEqualTo(2);
        assertThat(mine.maxTeams()).isEqualTo(5);
        assertThat(world.get.get(owner, study).pendingRequestCount()).isEqualTo(1);
    }

    /** 가입 신청이 없으면 앞으로 일정 수를 묻지 않고, 신청한 모임에 일정이 없으면 0이다. */
    @Test
    void countsUpcomingSchedulesOnlyForRequestedTeams() {
        UUID hiking = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(me, hiking);

        world.mine.list(me);
        assertThat(world.schedules.openUpcomingCalls()).isEmpty();

        UUID study = world.team(owner, JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, study);

        assertThat(world.mine.list(me).requests())
                .singleElement()
                .satisfies(pending -> assertThat(pending.upcomingCount()).isZero());
    }

    @Test
    void showsATeamWaitingForDeletionOnlyToTheOwner() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();
        world.joinWithToken(me, team);

        world.delete.delete(owner, team);

        assertThat(world.mine.list(me).teams()).isEmpty();
        assertThatThrownBy(() -> world.get.get(me, team)).isInstanceOf(TeamNotFoundException.class);
        TeamDetail seen = world.get.get(owner, team);
        assertThat(seen.team().status()).isEqualTo(TeamStatus.PENDING_DELETE);
        assertThat(seen.team().purgeAt()).isNotNull();
        assertThat(world.mine.list(owner).teams()).hasSize(1);
        assertThat(world.mine.list(owner).used()).as("삭제 대기는 내 모임 수에 들지 않는다").isZero();
    }

    @Test
    void asksScheduleGlancesOnceForAllMyTeamsAndFillsTheRestWithNone() {
        UUID hiking = world.team(owner, JoinPolicy.AUTO).team().id();
        UUID study = world.team(owner, JoinPolicy.AUTO).team().id();
        UUID book = world.team(me, JoinPolicy.AUTO).team().id();
        world.joinWithToken(me, hiking);
        world.joinWithToken(me, study);
        NextTeamSchedule review = new NextTeamSchedule(
                UUID.randomUUID(),
                "디자인 리뷰",
                Instant.parse("2026-10-05T05:00:00Z"),
                Instant.parse("2026-10-05T06:00:00Z"),
                false,
                "PLAIN");
        world.schedules.glance(hiking, new TeamScheduleGlance(Optional.of(review), 2));

        MyTeams mine = world.mine.list(me);

        assertThat(world.schedules.summaryCalls()).containsExactly(Set.of(hiking, study, book));
        assertThat(mine.teams())
                .filteredOn(detail -> detail.team().id().equals(hiking))
                .singleElement()
                .satisfies(detail -> {
                    assertThat(detail.schedules().next()).contains(review);
                    assertThat(detail.schedules().pendingApplications()).isEqualTo(2);
                });
        assertThat(mine.teams())
                .filteredOn(detail -> !detail.team().id().equals(hiking))
                .allSatisfy(detail -> assertThat(detail.schedules()).isEqualTo(TeamScheduleGlance.none()));
        assertThat(world.get.get(me, hiking).schedules().next()).contains(review);
    }
}
