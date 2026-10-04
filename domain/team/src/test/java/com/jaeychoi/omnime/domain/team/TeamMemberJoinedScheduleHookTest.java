package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;

import org.junit.jupiter.api.Test;

/**
 * 팀원이 들어오는 세 길(바로 들어오기·가입 신청 받기·받기로 바꾸며 자동 받기)이 모두 일정 쪽에 알린다 — 팀원 모두의 일정(기념일)에
 * 그 사람을 넣는 자리다. 신청만 남긴 사람은 아직 팀원이 아니라 알리지 않는다.
 */
class TeamMemberJoinedScheduleHookTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();
    private final UUID me = UUID.randomUUID();

    @Test
    void joiningRightAwayTellsTheScheduleSide() {
        UUID team = world.team(owner, JoinPolicy.AUTO).team().id();

        world.joinWithToken(me, team);

        assertThat(world.schedules.joined()).containsExactly(team + ":" + me);
    }

    @Test
    void aRequestTellsOnlyOnceAccepted() {
        UUID team = world.team(owner, JoinPolicy.APPROVAL).team().id();
        UUID request = world.joinWithToken(me, team).requestId();

        assertThat(world.schedules.joined()).isEmpty();

        world.accept.accept(owner, team, request);

        assertThat(world.schedules.joined()).containsExactly(team + ":" + me);
    }

    @Test
    void openingTheDoorTellsForEveryAcceptedRequest() {
        Team team = world.team(owner, JoinPolicy.APPROVAL).team();
        world.joinWithToken(me, team.id());

        world.edit.edit(owner, team.id(), team.version(), TeamFixtures.draft(JoinPolicy.AUTO), true);

        assertThat(world.schedules.joined()).containsExactly(team.id() + ":" + me);
    }
}
