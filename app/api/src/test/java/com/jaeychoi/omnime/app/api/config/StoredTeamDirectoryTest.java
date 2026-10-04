package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.team.TeamCard;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamMembership;
import com.jaeychoi.omnime.domain.team.InMemoryTeams;
import com.jaeychoi.omnime.domain.team.JoinPolicy;
import com.jaeychoi.omnime.domain.team.Team;
import com.jaeychoi.omnime.domain.team.TeamAllowance;
import com.jaeychoi.omnime.domain.team.TeamEvents;
import com.jaeychoi.omnime.domain.team.TeamFixtures;
import com.jaeychoi.omnime.domain.team.invite.InMemoryInviteCodeAttempts;
import com.jaeychoi.omnime.domain.team.join.InviteKey;
import com.jaeychoi.omnime.domain.team.join.JoinTeam;
import com.jaeychoi.omnime.domain.team.manage.CreateTeam;

/** 일정 쪽 창구를 모임 저장소로 채우는 자리 — 모임의 자리·상태·이름을 일정 쪽 타입으로 옮겨 담는다. */
class StoredTeamDirectoryTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final InMemoryTeams teams = new InMemoryTeams();
    private final StoredTeamDirectory directory = new StoredTeamDirectory(teams);
    private final UUID owner = UUID.randomUUID();
    private final UUID friend = UUID.randomUUID();
    private final UUID team = new CreateTeam(teams, userId -> new TeamAllowance(5, 10), TeamFixtures.DIGEST, CLOCK)
            .create(owner, TeamFixtures.draft("디자인팀", JoinPolicy.AUTO))
            .team()
            .id();

    {
        String token =
                teams.read(team).orElseThrow().revealInvite().orElseThrow().token();
        new JoinTeam(
                        teams,
                        userId -> new TeamAllowance(5, 10),
                        TeamFixtures.DIGEST,
                        new InMemoryInviteCodeAttempts(10),
                        TeamEvents.NONE,
                        CLOCK)
                .join(friend, InviteKey.token(token));
    }

    @Test
    void answersRolesOnlyForTeamMembers() {
        assertThat(directory.roleOf(team, owner)).contains(TeamMemberRole.OWNER);
        assertThat(directory.roleOf(team, friend)).contains(TeamMemberRole.MEMBER);
        assertThat(directory.roleOf(team, UUID.randomUUID())).isEmpty();
        assertThat(directory.roleOf(UUID.randomUUID(), owner)).isEmpty();
    }

    @Test
    void carriesTheStatusMembersAndCard() {
        Team created = teams.team(team);

        assertThat(directory.statusOf(team)).contains(TeamLifecycle.ACTIVE);
        assertThat(directory.statusOf(UUID.randomUUID())).isEmpty();
        assertThat(directory.membersOf(team))
                .extracting(TeamMembership::userId, TeamMembership::role)
                .containsExactly(tuple(owner, TeamMemberRole.OWNER), tuple(friend, TeamMemberRole.MEMBER));
        assertThat(directory.cardsOf(List.of(team, UUID.randomUUID())))
                .containsExactly(Map.entry(team, new TeamCard(team, "디자인팀", created.color())));
    }

    @Test
    void reportsATeamAwaitingDeletion() {
        teams.put(teams.team(team).markedForDeletion(NOW));

        assertThat(directory.statusOf(team)).contains(TeamLifecycle.PENDING_DELETE);
    }
}
