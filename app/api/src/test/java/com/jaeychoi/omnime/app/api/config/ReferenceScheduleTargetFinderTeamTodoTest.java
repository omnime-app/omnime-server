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
import com.jaeychoi.omnime.domain.interpretation.ai.ScheduleReference;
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
 * 정해 둔 대상 확인이 모임 할 일을 할 일로 본다 — 모임 일정은 종류가 없어 종류 id로는 알 수 없으니 성격으로 본다. 주인은 내 일정
 * 쪽에서, 참여자는 함께하는 쪽에서 읽는다.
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
    void theCreatorSeesTheTeamTodoAsATodo() {
        assertThat(finder.findWritable(CREATOR, ScheduleReference.fixed(todo.id())))
                .hasValueSatisfying(target -> assertThat(target.todo()).isTrue());
    }

    @Test
    void aParticipantSeesTheTeamTodoAsASharedTodo() {
        assertThat(finder.findWritable(AMY, ScheduleReference.fixed(todo.id()))).hasValueSatisfying(target -> {
            assertThat(target.todo()).isTrue();
            assertThat(target.candidate().shared()).isTrue();
        });
    }

    /** 고치거나 지우면 다른 사람에게도 닿는가 — 모임 일정, 함께 편집하는 남의 일정, 함께하는 사람이 있는 내 일정. 혼자 쓰는 일정만 아니다. */
    @Test
    void marksTargetsThatReachOthers() {
        ReferenceScheduleTargetFinder knowingMembers = new ReferenceScheduleTargetFinder(
                schedules,
                new InMemoryScheduleCategoryRepository(),
                new InMemoryScheduleCompletions(),
                userId -> SEOUL,
                Clock.fixed(Instant.parse("2026-09-28T01:00:00Z"), ZoneOffset.UTC),
                new InMemoryScheduleOccurrenceOverrides(schedules),
                new ResolveScheduleAccess(members, records, teams),
                new MemberSharedTargetSchedules(members, schedules),
                members::ownerCategoryTypesOf,
                userId -> records.ownedOfTypes(userId, Set.of(TeamCategoryType.TODO)),
                scheduleId -> !members.membersOf(scheduleId).isEmpty());
        Schedule alone = personalSchedule("혼자 운동");
        Schedule withAmy = personalSchedule("에이미와 저녁");
        members.join(withAmy.id(), AMY, ScheduleRole.VIEWER);

        assertThat(knowingMembers.findWritable(CREATOR, ScheduleReference.fixed(meeting.id())))
                .as("모임 일정")
                .hasValueSatisfying(target -> assertThat(target.reachesOthers()).isTrue());
        assertThat(knowingMembers.findWritable(AMY, ScheduleReference.fixed(meeting.id())))
                .as("함께 편집하는 남의 일정")
                .hasValueSatisfying(target -> assertThat(target.reachesOthers()).isTrue());
        assertThat(knowingMembers.findWritable(CREATOR, ScheduleReference.fixed(withAmy.id())))
                .as("함께하는 사람이 있는 내 일정")
                .hasValueSatisfying(target -> assertThat(target.reachesOthers()).isTrue());
        assertThat(knowingMembers.findWritable(CREATOR, ScheduleReference.fixed(alone.id())))
                .as("혼자 쓰는 내 일정")
                .hasValueSatisfying(target -> assertThat(target.reachesOthers()).isFalse());
    }

    private Schedule personalSchedule(String title) {
        return schedules.save(Schedule.create(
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
}
