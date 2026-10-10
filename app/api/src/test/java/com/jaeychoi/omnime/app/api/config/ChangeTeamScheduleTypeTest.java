package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.history.InMemoryScheduleEditHistory;
import com.jaeychoi.omnime.domain.schedule.history.RecordScheduleEdit;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditChange;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditEntry;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditField;
import com.jaeychoi.omnime.domain.schedule.history.ScheduleEditKind;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.port.BlockedPeople;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.SchedulePermissionDeniedException;
import com.jaeychoi.omnime.domain.schedule.sharing.link.InMemoryShareLinks;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleEvents;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleTypeChangeNotAllowedException;
import com.jaeychoi.omnime.domain.schedule.team.create.ChangeParticipantsCanEdit;
import com.jaeychoi.omnime.domain.schedule.team.create.CreateTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.team.respond.AnswerTeamInvite;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/**
 * 모임 일정의 성격 바꾸기 — 주인만, 개인 성격 바꾸기와 같은 정리(할 일의 단계는 메모로, 여정은 하루 종일·반복 없음, 챌린지는 받은
 * 반복), 체크 기록은 그대로, 기념일과 다른 성격 사이는 막는다.
 */
class ChangeTeamScheduleTypeTest {

    private static final Instant NOW = Instant.parse("2026-10-04T03:00:00Z");
    private static final OffsetDateTime TOMORROW = OffsetDateTime.parse("2026-10-05T10:00:00+09:00");
    private static final UUID LEADER = UUID.randomUUID();
    private static final UUID CREATOR = UUID.randomUUID();
    private static final UUID AMY = UUID.randomUUID();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryTeamScheduleRecords records = new InMemoryTeamScheduleRecords();
    private final InMemoryTeamDirectory teams = new InMemoryTeamDirectory();
    private final InMemoryShareLinks links = new InMemoryShareLinks(schedules, members);
    private final ResolveScheduleAccess access = new ResolveScheduleAccess(members, records, teams);
    private final TransactionTemplate transactions = new TransactionTemplate(new NoTransactions());
    private final ChangeTeamScheduleType change = new ChangeTeamScheduleType(
            access,
            records,
            schedules,
            new ScheduleCategoryTypeChangePlan(schedules, steps, transactions),
            transactions);
    private final CreateTeamSchedule create =
            new CreateTeamSchedule(schedules, teams, records, links, TeamScheduleEvents.NONE, clock);
    private final UUID team = teams.team("디자인팀", LEADER);

    {
        members.teamRecords = records;
        teams.join(team, CREATOR, TeamMemberRole.MEMBER);
        teams.join(team, AMY, TeamMemberRole.MEMBER);
    }

    private Schedule typed(TeamCategoryType type, ScheduleRecurrence recurrence) {
        NewSchedule input = new NewSchedule(
                "보고서",
                "초안",
                TOMORROW,
                TOMORROW.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                recurrence,
                null);
        return create.create(CREATOR, team, new NewTeamSchedule(input, type, TeamAudience.ALL, List.of(), null));
    }

    private TeamCategoryType typeOf(Schedule schedule) {
        return records.teamOf(schedule.id()).orElseThrow().categoryType();
    }

    @Test
    void movesATodosStepsIntoTheMemoLikeAPersonalTypeChange() {
        Schedule todo = typed(TeamCategoryType.TODO, ScheduleRecurrence.NONE);
        steps.replace(todo.id(), List.of(new ScheduleStep(UUID.randomUUID(), "자료 모으기", 0, null)));

        change.change(CREATOR, todo.id(), TeamCategoryType.PLAIN, null);

        assertThat(typeOf(todo)).isEqualTo(TeamCategoryType.PLAIN);
        assertThat(steps.of(todo.id())).isEmpty();
        assertThat(schedules.findById(todo.id()).orElseThrow().description()).contains("☐ 자료 모으기");
    }

    @Test
    void foldsIntoAnItineraryAndTakesTheGivenRecurrenceForAChallenge() {
        Schedule weekly = typed(TeamCategoryType.PLAIN, ScheduleRecurrence.WEEKLY);
        Schedule once = typed(TeamCategoryType.PLAIN, ScheduleRecurrence.NONE);

        change.change(CREATOR, weekly.id(), TeamCategoryType.ITINERARY, null);
        change.change(CREATOR, once.id(), TeamCategoryType.CHALLENGE, "DAILY");

        Schedule trip = schedules.findById(weekly.id()).orElseThrow();
        assertThat(trip.allDay()).isTrue();
        assertThat(trip.recurrence()).isEqualTo(ScheduleRecurrence.NONE);
        assertThat(typeOf(weekly)).isEqualTo(TeamCategoryType.ITINERARY);
        assertThat(schedules.findById(once.id()).orElseThrow().recurrence()).isEqualTo(ScheduleRecurrence.DAILY);
        assertThat(typeOf(once)).isEqualTo(TeamCategoryType.CHALLENGE);
    }

    /** 성격 바꾸기도 수정 기록이다 — 성격과, 그것을 따라 바뀐 메모·하위 작업이 한 줄이다. 모임 일정은 만들 때 첫 줄을 남긴다. */
    @Test
    void recordsTheTypeChangeAndWhatFollowedItInTheEditHistory() {
        InMemoryScheduleEditHistory history = new InMemoryScheduleEditHistory();
        RecordScheduleEdit edits =
                new RecordScheduleEdit(history, schedules, steps, new InMemoryCourseStops(), members, records, clock);
        CreateTeamSchedule recordingCreate = new CreateTeamSchedule(
                schedules, teams, records, links, TeamScheduleEvents.NONE, BlockedPeople.NONE, clock, edits);
        ChangeTeamScheduleType recordingChange = new ChangeTeamScheduleType(
                access,
                records,
                schedules,
                new ScheduleCategoryTypeChangePlan(schedules, steps, transactions),
                transactions,
                TeamScheduleChanges.none(),
                edits);
        NewSchedule input = new NewSchedule(
                "보고서", "초안", TOMORROW, TOMORROW.plusHours(1), false, "Asia/Seoul", null, null, List.of());
        Schedule todo = recordingCreate.create(
                CREATOR, team, new NewTeamSchedule(input, TeamCategoryType.TODO, TeamAudience.ALL, List.of(), null));
        steps.replace(todo.id(), List.of(new ScheduleStep(UUID.randomUUID(), "자료 모으기", 0, null)));

        recordingChange.change(CREATOR, todo.id(), TeamCategoryType.PLAIN, null);

        List<ScheduleEditEntry> entries = history.of(todo.id());
        assertThat(entries)
                .extracting(ScheduleEditEntry::kind)
                .containsExactly(ScheduleEditKind.EDITED, ScheduleEditKind.CREATED);
        assertThat(entries.get(0).editorId()).isEqualTo(CREATOR);
        assertThat(entries.get(0).changes())
                .extracting(ScheduleEditChange::field)
                .containsExactly(ScheduleEditField.NOTES, ScheduleEditField.CATEGORY_TYPE, ScheduleEditField.STEPS);
        assertThat(entries.get(0).changes().get(1).before().categoryType()).isEqualTo("TODO");
        assertThat(entries.get(0).changes().get(1).after().categoryType()).isEqualTo("PLAIN");
    }

    @Test
    void onlyTheOwnerChangesTheType() {
        Schedule meeting = typed(TeamCategoryType.PLAIN, ScheduleRecurrence.NONE);
        new AnswerTeamInvite(access, links, records, teams, TeamScheduleEvents.NONE, clock)
                .answer(AMY, meeting.id(), TeamScheduleAnswer.JOIN);

        assertThatThrownBy(() -> change.change(AMY, meeting.id(), TeamCategoryType.TODO, null))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.OWNER_ONLY));
        assertThat(typeOf(meeting)).isEqualTo(TeamCategoryType.PLAIN);
    }

    /** 참여자도 고칠 수 있게 켠 일정이어도 성격은 주인만 바꾼다. 주인이 바꾸면 그 설정은 그대로다. */
    @Test
    void onlyTheOwnerChangesTheTypeEvenWhenParticipantsMayEdit() {
        Schedule meeting = typed(TeamCategoryType.PLAIN, ScheduleRecurrence.NONE);
        new AnswerTeamInvite(access, links, records, teams, TeamScheduleEvents.NONE, clock)
                .answer(AMY, meeting.id(), TeamScheduleAnswer.JOIN);
        new ChangeParticipantsCanEdit(access, records).change(CREATOR, meeting.id(), true);

        assertThat(access.of(AMY, meeting.id()).canEdit()).isTrue();
        assertThatThrownBy(() -> change.change(AMY, meeting.id(), TeamCategoryType.TODO, null))
                .isInstanceOfSatisfying(SchedulePermissionDeniedException.class, e -> assertThat(e.reason())
                        .isEqualTo(SchedulePermissionDeniedException.Reason.OWNER_ONLY));

        change.change(CREATOR, meeting.id(), TeamCategoryType.TODO, null);

        assertThat(typeOf(meeting)).isEqualTo(TeamCategoryType.TODO);
        assertThat(records.teamOf(meeting.id()).orElseThrow().participantsCanEdit())
                .isTrue();
    }

    @Test
    void refusesMovingIntoOrOutOfAnAnniversary() {
        Schedule meeting = typed(TeamCategoryType.PLAIN, ScheduleRecurrence.NONE);
        Schedule birthday = typed(TeamCategoryType.ANNIVERSARY, ScheduleRecurrence.YEARLY);

        assertThatThrownBy(() -> change.change(CREATOR, meeting.id(), TeamCategoryType.ANNIVERSARY, null))
                .isInstanceOf(TeamScheduleTypeChangeNotAllowedException.class);
        assertThatThrownBy(() -> change.change(CREATOR, birthday.id(), TeamCategoryType.PLAIN, null))
                .isInstanceOf(TeamScheduleTypeChangeNotAllowedException.class);
        change.change(CREATOR, birthday.id(), TeamCategoryType.ANNIVERSARY, null);
        assertThat(typeOf(birthday)).isEqualTo(TeamCategoryType.ANNIVERSARY);
    }

    /** 트랜잭션이 없는 대역. 대역 저장소는 한 번에 적힌다. */
    private static final class NoTransactions extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
