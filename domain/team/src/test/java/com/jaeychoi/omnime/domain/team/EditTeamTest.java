package com.jaeychoi.omnime.domain.team;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.team.join.TeamJoinRequest;
import com.jaeychoi.omnime.domain.team.manage.EditedTeam;
import com.jaeychoi.omnime.domain.team.manage.TeamEndsBeforeSchedulesException;

class EditTeamTest {

    private final TeamWorld world = new TeamWorld();
    private final UUID owner = UUID.randomUUID();

    @Test
    void editsTheTeamAndBumpsTheVersionButRefusesAStaleVersion() {
        Team team = world.team(owner, JoinPolicy.APPROVAL).team();

        EditedTeam edited = world.edit.edit(
                owner, team.id(), team.version(), TeamFixtures.draft("  가을 산행 ", JoinPolicy.APPROVAL), false);

        assertThat(edited.team().name()).isEqualTo("가을 산행");
        assertThat(edited.team().version()).isEqualTo(team.version() + 1);
        assertThatThrownBy(() -> world.edit.edit(
                        owner, team.id(), team.version(), TeamFixtures.draft(JoinPolicy.APPROVAL), false))
                .isInstanceOf(TeamChangedException.class);
    }

    @Test
    void acceptsWaitingRequestsInOrderUpToTheSeatsWhenSwitchingToAutoWithAcceptPending() {
        world.limits.put(owner, new TeamAllowance(5, 3));
        Team team = world.team(owner, JoinPolicy.APPROVAL).team();
        UUID first = UUID.randomUUID();
        UUID second = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        world.joinWithToken(first, team.id());
        world.joinWithToken(second, team.id());
        world.joinWithToken(third, team.id());

        EditedTeam edited =
                world.edit.edit(owner, team.id(), team.version(), TeamFixtures.draft(JoinPolicy.AUTO), true);

        assertThat(edited.team().joinPolicy()).isEqualTo(JoinPolicy.AUTO);
        assertThat(edited.acceptedUserIds()).containsExactly(first, second);
        assertThat(world.teams.read(team.id()).orElseThrow().pendingRequests())
                .extracting(TeamJoinRequest::userId)
                .containsExactly(third);
    }

    @Test
    void leavesWaitingRequestsAloneWhenSwitchingToAutoWithoutAcceptPending() {
        Team team = world.team(owner, JoinPolicy.APPROVAL).team();
        world.joinWithToken(UUID.randomUUID(), team.id());

        EditedTeam edited =
                world.edit.edit(owner, team.id(), team.version(), TeamFixtures.draft(JoinPolicy.AUTO), false);

        assertThat(edited.acceptedUserIds()).isEmpty();
        assertThat(world.teams.read(team.id()).orElseThrow().pendingRequests()).hasSize(1);
    }

    @Test
    void refusesAnEndDateBeforeTheLastUpcomingScheduleOrInThePast() {
        Team team = world.team(owner, JoinPolicy.APPROVAL).team();
        Instant lastSchedule = world.clock.instant().plus(Duration.ofDays(30));
        world.schedules.latestEnd(team.id(), lastSchedule);

        assertThatThrownBy(() -> world.edit.edit(owner, team.id(), team.version(), ending(Duration.ofDays(10)), false))
                .isInstanceOf(TeamEndsBeforeSchedulesException.class);
        assertThatThrownBy(() -> world.edit.edit(owner, team.id(), team.version(), ending(Duration.ofDays(-1)), false))
                .isInstanceOf(InvalidTeamException.class);
        assertThat(world.edit
                        .edit(owner, team.id(), team.version(), ending(Duration.ofDays(31)), false)
                        .team()
                        .endPolicy())
                .isEqualTo(EndPolicy.ARCHIVE);
    }

    @Test
    void onlyTheOwnerEditsAndOnlyAnActiveTeam() {
        Team team = world.team(owner, JoinPolicy.AUTO).team();
        UUID member = UUID.randomUUID();
        world.joinWithToken(member, team.id());

        assertThatThrownBy(() ->
                        world.edit.edit(member, team.id(), team.version(), TeamFixtures.draft(JoinPolicy.AUTO), false))
                .isInstanceOf(TeamOwnerOnlyException.class);

        world.archive(team.id());
        long version = world.teams.team(team.id()).version();
        assertThatThrownBy(() -> world.edit.edit(owner, team.id(), version, TeamFixtures.draft(JoinPolicy.AUTO), false))
                .isInstanceOf(TeamEndedException.class);
    }

    @Test
    void rejectsADraftWithOnlyOneOfTheEndFieldsOrABlankName() {
        assertThatThrownBy(() -> new TeamDraft("모임", null, null, "#000000", null, null, Instant.now(), null))
                .isInstanceOf(InvalidTeamException.class);
        assertThatThrownBy(() -> new TeamDraft(" ", null, null, "#000000", null, null, null, null))
                .isInstanceOf(InvalidTeamException.class);
        assertThatThrownBy(() -> new TeamDraft("가".repeat(21), null, null, "#000000", null, null, null, null))
                .isInstanceOf(InvalidTeamException.class);
        TeamDraft defaults = new TeamDraft("모임", " ", null, "#000000", null, null, null, null);
        assertThat(defaults.description()).isNull();
        assertThat(defaults.visibility()).isEqualTo(TeamVisibility.PRIVATE);
        assertThat(defaults.joinPolicy()).isEqualTo(JoinPolicy.APPROVAL);
    }

    private TeamDraft ending(Duration fromNow) {
        return new TeamDraft(
                "주말 등산",
                null,
                null,
                "#FF8A00",
                null,
                JoinPolicy.APPROVAL,
                world.clock.instant().plus(fromNow),
                EndPolicy.ARCHIVE);
    }
}
