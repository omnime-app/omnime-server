package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.UUID;

import org.junit.jupiter.api.Test;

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

        MyTeams mine = world.mine.list(me);

        assertThat(mine.teams()).extracting(detail -> detail.team().id()).containsExactly(hiking);
        assertThat(mine.teams().getFirst().myRole()).isEqualTo(TeamRole.MEMBER);
        assertThat(mine.teams().getFirst().memberCount()).isEqualTo(2);
        assertThat(mine.teams().getFirst().pendingRequestCount())
                .as("멤버에게는 가입 신청 수가 보이지 않는다")
                .isZero();
        assertThat(mine.requests()).singleElement().satisfies(pending -> {
            assertThat(pending.request().id()).isEqualTo(request);
            assertThat(pending.team().id()).isEqualTo(study);
        });
        assertThat(mine.used()).isEqualTo(2);
        assertThat(mine.maxTeams()).isEqualTo(5);
        assertThat(world.get.get(owner, study).pendingRequestCount()).isEqualTo(1);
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
}
