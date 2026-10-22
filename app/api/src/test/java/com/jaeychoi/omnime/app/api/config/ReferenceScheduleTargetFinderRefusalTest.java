package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.category.InMemoryScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.proposal.BlockedMatch;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.InMemoryScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * AI 대화에서 {@code #}으로 고른 일정을 왜 바꿀 수 없는지 — 참여자 수정이 꺼진 모임 일정은 만든 사람만 수정, 남이 만든 일정의 삭제는
 * 만든 사람만, 종료된 모임의 일정은 누구도. 바꿀 수 있거나 볼 수 없는 일정에는 까닭이 없다.
 */
class ReferenceScheduleTargetFinderRefusalTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID CREATOR = UUID.randomUUID();
    private static final UUID AMY = UUID.randomUUID();
    private static final UUID STRANGER = UUID.randomUUID();
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-10-25T07:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final UUID team = teams.team("러닝 크루", CREATOR);
    private final ReferenceScheduleTargetFinder finder = new ReferenceScheduleTargetFinder(
            schedules,
            new InMemoryScheduleCategoryRepository(),
            new InMemoryScheduleCompletions(),
            userId -> SEOUL,
            Clock.fixed(Instant.parse("2026-10-22T01:00:00Z"), ZoneOffset.UTC),
            null,
            null,
            null,
            0,
            new InMemoryScheduleOccurrenceOverrides(schedules),
            new ResolveScheduleAccess(members, records, teams),
            new MemberSharedTargetSchedules(members, schedules),
            members::ownerCategoryTypesOf,
            userId -> records.ownedOfTypes(userId, Set.of(TeamCategoryType.TODO)));

    private final Schedule locked = teamSchedule("한강 러닝", false);
    private final Schedule open = teamSchedule("장거리 러닝", true);

    {
        members.teamRecords = records;
        teams.join(team, AMY, TeamMemberRole.MEMBER);
        members.join(locked.id(), AMY, ScheduleRole.EDITOR);
        members.join(open.id(), AMY, ScheduleRole.EDITOR);
    }

    @Test
    void aParticipantCannotEditWhenOnlyTheCreatorMay() {
        assertThat(finder.refusalOf(AMY, locked.id(), ProposalType.UPDATE))
                .hasValue(BlockedMatch.refused(BlockedMatch.Kind.EDIT_NOT_ALLOWED, "한강 러닝"));
        assertThat(finder.refusalOf(AMY, open.id(), ProposalType.UPDATE)).isEmpty();
    }

    /** 함께 편집하는 사람도 지우지는 못한다 — 지우기는 만든 사람만이다. */
    @Test
    void onlyTheCreatorMayDelete() {
        assertThat(finder.refusalOf(AMY, open.id(), ProposalType.CANCEL))
                .hasValue(BlockedMatch.refused(BlockedMatch.Kind.DELETE_NOT_ALLOWED, "장거리 러닝"));
        assertThat(finder.refusalOf(CREATOR, open.id(), ProposalType.CANCEL)).isEmpty();
    }

    @Test
    void nobodyChangesTheSchedulesOfAnEndedTeam() {
        teams.changeStatus(team, TeamLifecycle.ARCHIVED);

        assertThat(finder.refusalOf(CREATOR, open.id(), ProposalType.UPDATE))
                .hasValue(BlockedMatch.refused(BlockedMatch.Kind.TEAM_ENDED, "장거리 러닝"));
    }

    /** 볼 수 없는 일정은 까닭을 말하지 않는다 — 남의 일정이 있는지를 알려 주게 된다. */
    @Test
    void saysNothingAboutAScheduleItCannotSee() {
        assertThat(finder.refusalOf(STRANGER, locked.id(), ProposalType.UPDATE)).isEmpty();
        assertThat(finder.refusalOf(AMY, UUID.randomUUID(), ProposalType.UPDATE))
                .isEmpty();
    }

    private Schedule teamSchedule(String title, boolean participantsCanEdit) {
        Schedule saved = schedules.save(Schedule.create(
                CREATOR,
                new NewSchedule(
                        title,
                        null,
                        START,
                        START.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
        records.attach(saved.id(), CREATOR, team, TeamAudience.ALL, true, TeamCategoryType.PLAIN, participantsCanEdit);
        return saved;
    }
}
