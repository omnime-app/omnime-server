package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinBlockedReason;
import com.jaeychoi.omnime.domain.team.join.JoinOutcome;
import com.jaeychoi.omnime.domain.team.join.JoinRequestStatus;
import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.support.common.PlanLimit;
import com.jaeychoi.omnime.support.common.PlanLimitExceededException;

/**
 * 내 모임 수 한도(무료 5개)의 경계값. 내 모임 수 = 모임장·멤버인 진행·끝난 모임 + 진행 중인 모임에 남긴 기다리는 신청이다. 4개일 때
 * 만들기·바로 들어가기·신청이 모두 열리고, 5개가 되는 순간 셋 다 {@code TEAM_LIMIT}으로 닫혀야 한다 — 하나라도 어긋나면 사용자는
 * 광고한 숫자보다 하나 적게 쓰거나 여섯 번째 모임에 들어간다.
 *
 * <p>섞인 경우를 따로 본다. 끝난 모임과 기다리는 신청은 세고, 삭제 대기는 세지 않는다. 한도의 바로 그 자리에서 어느 쪽에 드느냐가
 * 갈리기 때문이다.
 */
class TeamCountLimitBoundaryTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID me = UUID.randomUUID();

    /** 4개면 다섯 번째 모임을 만들 수 있다. 여기서 막히면 한도가 광고보다 하나 작다. */
    @Test
    void createsTheFifthTeamAtFour() {
        ownTeams(me, 4);

        world.team(me, JoinPolicy.AUTO);

        assertThat(world.teams.teamCountOf(me)).as("다섯 번째까지 만들어진다").isEqualTo(5);
    }

    @Test
    void joinsAnOpenTeamAtFour() {
        ownTeams(me, 4);
        UUID open = world.team(UUID.randomUUID(), JoinPolicy.AUTO).team().id();

        assertThat(world.joinWithToken(me, open).outcome()).isEqualTo(JoinOutcome.JOINED);
        assertThat(world.teams.teamCountOf(me)).isEqualTo(5);
    }

    @Test
    void appliesAtFourAndTheRequestItselfFillsTheFifthPlace() {
        ownTeams(me, 4);
        UUID approval =
                world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();

        assertThat(world.joinWithToken(me, approval).outcome()).isEqualTo(JoinOutcome.REQUESTED);
        assertThat(world.teams.teamCountOf(me)).as("기다리는 신청도 한 자리다").isEqualTo(5);
    }

    /** 5개가 되면 만들기·바로 들어가기·신청이 모두 같은 {@code TEAM_LIMIT}으로 닫힌다. */
    @Test
    void refusesCreateJoinAndApplyAtFive() {
        ownTeams(me, 5);
        UUID open = world.team(UUID.randomUUID(), JoinPolicy.AUTO).team().id();
        UUID approval =
                world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();

        assertTeamLimit(() -> world.team(me, JoinPolicy.AUTO));
        assertTeamLimit(() -> world.joinWithToken(me, open));
        assertTeamLimit(() -> world.joinWithToken(me, approval));
        assertThat(world.teams.teamCountOf(me)).as("막힌 시도는 아무것도 남기지 않는다").isEqualTo(5);
        assertThat(world.teams.requests(approval)).isEmpty();
    }

    /** 미리보기도 같은 자리에서 갈린다 — 4개면 까닭이 없고 5개면 {@code TEAM_LIMIT}이다. */
    @Test
    void previewReportsTheLimitOnlyAtFive() {
        UUID open = world.team(UUID.randomUUID(), JoinPolicy.AUTO).team().id();
        String token = tokenOf(open);
        ownTeams(me, 4);

        assertThat(world.resolve.resolve(me, InviteKey.token(token)).blockedReason())
                .as("4개면 막지 않는다")
                .isNull();

        world.team(me, JoinPolicy.AUTO);

        assertThat(world.resolve.resolve(me, InviteKey.token(token)).blockedReason())
                .isEqualTo(JoinBlockedReason.TEAM_LIMIT);
    }

    /** 진행 3 + 끝남 1 + 기다리는 신청 1 = 5. 끝난 모임과 신청을 빼먹으면 여기서 여섯 번째가 열린다. */
    @Test
    void countsArchivedTeamsAndPendingRequestsTowardTheFive() {
        ownTeams(me, 3);
        UUID archived = world.team(me, JoinPolicy.AUTO).team().id();
        world.archive(archived);
        UUID applied = world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, applied);
        UUID open = world.team(UUID.randomUUID(), JoinPolicy.AUTO).team().id();

        assertThat(world.teams.teamCountOf(me)).isEqualTo(5);
        assertTeamLimit(() -> world.team(me, JoinPolicy.AUTO));
        assertTeamLimit(() -> world.joinWithToken(me, open));
    }

    /** 진행 4 + 삭제 대기 1 → 4다. 삭제 대기를 세면 되살릴 수도 없는 모임 때문에 다섯 번째가 막힌다. */
    @Test
    void doesNotCountAPendingDeleteTeamSoTheFifthIsStillOpen() {
        ownTeams(me, 4);
        UUID deleted = world.team(me, JoinPolicy.AUTO).team().id();
        world.delete.delete(me, deleted);

        assertThat(world.teams.teamCountOf(me)).isEqualTo(4);

        world.team(me, JoinPolicy.AUTO);

        assertThat(world.teams.teamCountOf(me)).isEqualTo(5);
    }

    /**
     * 기다리는 신청이 남은 채 모임이 끝남이 되면 그 신청은 더는 세지 않는다(고정). 실제로는 끝나는 날 작업이 신청을 거절로 닫지만,
     * 세는 규칙은 닫히기 전에도 "진행 중인 모임의 신청만"이다.
     */
    @Test
    void stopsCountingAPendingRequestOnceItsTeamIsArchived() {
        ownTeams(me, 4);
        UUID applied = world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, applied);
        assertThat(world.teams.teamCountOf(me)).isEqualTo(5);

        world.archive(applied);

        assertThat(world.teams.requests(applied))
                .extracting(TeamJoinRequest::status)
                .as("신청은 아직 기다리는 채다")
                .containsExactly(JoinRequestStatus.PENDING);
        assertThat(world.teams.teamCountOf(me)).as("끝난 모임에 남은 신청은 세지 않는다").isEqualTo(4);
    }

    /** 삭제 대기가 된 모임의 신청도 세지 않는다(고정). 상태만 바꿔 신청이 기다리는 채로 남은 경우를 만든다. */
    @Test
    void stopsCountingAPendingRequestOnceItsTeamIsPendingDelete() {
        ownTeams(me, 4);
        UUID applied = world.team(UUID.randomUUID(), JoinPolicy.APPROVAL).team().id();
        world.joinWithToken(me, applied);

        world.teams.put(world.teams.team(applied).markedForDeletion(world.clock.instant()));

        assertThat(world.teams.requests(applied))
                .extracting(TeamJoinRequest::status)
                .containsExactly(JoinRequestStatus.PENDING);
        assertThat(world.teams.teamCountOf(me)).isEqualTo(4);
    }

    /**
     * 진행 4 + 신청 1 = 5인 사람의 신청을 받아도 막지 않는다. 신청이 이미 한 자리를 차지하고 있으므로 멤버이 되어도 수는 5 그대로다 —
     * 받기에서 다시 세어 막으면 한도 안에서 남긴 신청을 영영 받을 수 없다.
     */
    @Test
    void acceptsTheRequestOfSomeoneWhoseFifthPlaceIsThatVeryRequest() {
        UUID owner = UUID.randomUUID();
        ownTeams(me, 4);
        UUID applied = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID requestId = world.joinWithToken(me, applied).requestId();

        world.accept.accept(owner, applied, requestId);

        assertThat(world.teams.read(applied).orElseThrow().roleOf(me)).contains(TeamRole.MEMBER);
        assertThat(world.teams.teamCountOf(me)).as("신청이 멤버이 되었을 뿐 수는 그대로다").isEqualTo(5);
    }

    /** 내 모임 수는 <b>내</b> 요금제로 잰다. 한도가 6인 사람은 5개에서 하나 더 들어간다. */
    @Test
    void measuresMyTeamCountByMyOwnPlan() {
        world.limits.put(me, new TeamAllowance(6, 10));
        ownTeams(me, 5);
        UUID open = world.team(UUID.randomUUID(), JoinPolicy.AUTO).team().id();

        assertThat(world.joinWithToken(me, open).outcome()).isEqualTo(JoinOutcome.JOINED);
        assertTeamLimit(() -> world.team(me, JoinPolicy.AUTO));
    }

    private void ownTeams(UUID userId, int count) {
        for (int i = 0; i < count; i++) {
            world.clock.advance(Duration.ofSeconds(1));
            world.team(userId, JoinPolicy.AUTO);
        }
    }

    private String tokenOf(UUID teamId) {
        return world.teams
                .read(teamId)
                .orElseThrow()
                .revealInvite()
                .orElseThrow()
                .token();
    }

    private static void assertTeamLimit(ThrowingCallable call) {
        assertThatThrownBy(call)
                .isInstanceOfSatisfying(PlanLimitExceededException.class, failure -> assertThat(failure.limit())
                        .isEqualTo(PlanLimit.TEAM_LIMIT));
    }
}
