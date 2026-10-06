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
import com.jaeychoi.omnime.domain.interpretation.ai.ReferenceScope;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleTargetCandidate;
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
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * "할 일만" 대상 찾기가 모임 할 일도 찾는다 — 모임 일정은 종류가 없어 종류 id로는 걸리지 않으니 성격으로 더한다. 주인은 내 일정
 * 쪽에서, 참여자는 함께하는 쪽에서 찾고, "할 일 아닌 것"에는 들지 않는다. 숨긴 모임 일정은 어디에도 없다.
 */
class ReferenceScheduleTargetFinderTeamTodoTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID CREATOR = UUID.randomUUID();
    private static final UUID AMY = UUID.randomUUID();
    private static final OffsetDateTime START = OffsetDateTime.parse("2026-09-30T15:00:00+09:00");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final UUID team = teams.team("디자인팀", CREATOR);
    private final ReferenceScheduleTargetFinder finder = new ReferenceScheduleTargetFinder(
            schedules,
            new InMemoryScheduleCategoryRepository(),
            new InMemoryScheduleCompletions(),
            userId -> SEOUL,
            Clock.fixed(Instant.parse("2026-09-28T01:00:00Z"), ZoneOffset.UTC),
            null,
            null,
            null,
            0,
            new InMemoryScheduleOccurrenceOverrides(schedules),
            new ResolveScheduleAccess(members, records, teams),
            new MemberSharedTargetSchedules(members, schedules),
            members::ownerCategoryTypesOf,
            userId -> records.ownedOfTypes(userId, Set.of(TeamCategoryType.TODO)));

    private final Schedule todo = teamSchedule("보고서", TeamCategoryType.TODO);
    private final Schedule meeting = teamSchedule("회의", TeamCategoryType.PLAIN);
    private final Schedule hidden = teamSchedule("숨긴 보고서", TeamCategoryType.TODO);

    {
        members.teamRecords = records;
        teams.join(team, AMY, TeamMemberRole.MEMBER);
        members.join(todo.id(), AMY, ScheduleRole.EDITOR);
        members.join(meeting.id(), AMY, ScheduleRole.EDITOR);
        records.hide(hidden.id(), Instant.parse("2026-09-27T00:00:00Z"));
    }

    @Test
    void theCreatorFindsTheTeamTodoOnlyAmongTodos() {
        assertThat(finder.findTodoCandidates(CREATOR, thatDay(), 20))
                .extracting(ScheduleTargetCandidate::scheduleId)
                .containsExactly(todo.id());
        assertThat(finder.findNonTodoCandidates(CREATOR, thatDay(), 20))
                .extracting(ScheduleTargetCandidate::scheduleId)
                .doesNotContain(todo.id());
        assertThat(finder.findWritable(CREATOR, ScheduleReference.fixed(todo.id())))
                .hasValueSatisfying(target -> assertThat(target.todo()).isTrue());
    }

    @Test
    void aParticipantFindsTheTeamTodoAsASharedTodo() {
        assertThat(finder.findTodoCandidates(AMY, thatDay(), 20))
                .extracting(ScheduleTargetCandidate::scheduleId, ScheduleTargetCandidate::shared)
                .containsExactly(org.assertj.core.groups.Tuple.tuple(todo.id(), true));
        assertThat(finder.findNonTodoCandidates(AMY, thatDay(), 20))
                .extracting(ScheduleTargetCandidate::scheduleId)
                .containsExactly(meeting.id());
    }

    private Schedule teamSchedule(String title, TeamCategoryType type) {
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
        records.attach(saved.id(), CREATOR, team, TeamAudience.ALL, true, type);
        return saved;
    }

    private static ScheduleReference thatDay() {
        return new ScheduleReference(
                ReferenceScope.ONE, null, START.withHour(0), START.withHour(0).plusDays(1), null, null);
    }
}
