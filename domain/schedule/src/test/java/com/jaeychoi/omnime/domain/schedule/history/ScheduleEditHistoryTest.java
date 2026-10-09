package com.jaeychoi.omnime.domain.schedule.history;

import static com.jaeychoi.omnime.domain.schedule.history.ScheduleEditSnapshotTest.meeting;
import static com.jaeychoi.omnime.domain.schedule.history.ScheduleEditSnapshotTest.update;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.course.InMemoryCourseStops;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.sharing.EditSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenField;
import com.jaeychoi.omnime.domain.schedule.sharing.HiddenFields;
import com.jaeychoi.omnime.domain.schedule.sharing.InMemoryScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.sharing.ResolveScheduleAccess;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.sharing.UpdateSharedSchedule;
import com.jaeychoi.omnime.domain.schedule.step.InMemoryScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamDirectory;
import com.jaeychoi.omnime.domain.schedule.team.InMemoryTeamScheduleRecords;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.domain.schedule.usecase.CreateSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * 수정 기록을 남기는 규칙(기획 2026-10-09). 함께 보는 일정에서 누가 바꿨든(소유자 포함) 한 줄이고, 체크·알림만 바꾼 것은 줄이 아니며, 혼자 쓰는
 * 일정의 수정은 남지 않는다. 만든 줄은 늘 남는다.
 */
class ScheduleEditHistoryTest {

    private static final Instant NOW = Instant.parse("2026-10-09T03:00:00Z");
    private static final UUID OWNER = UUID.randomUUID();
    private static final UUID EDITOR = UUID.randomUUID();
    private static final UUID VIEWER = UUID.randomUUID();

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleMembers members = new InMemoryScheduleMembers(schedules);
    private final InMemoryScheduleSteps steps = new InMemoryScheduleSteps();
    private final InMemoryTeamScheduleRecords teamRecords = new InMemoryTeamScheduleRecords();
    private final InMemoryScheduleEditHistory history = new InMemoryScheduleEditHistory();
    private final RecordScheduleEdit edits =
            new RecordScheduleEdit(history, schedules, steps, new InMemoryCourseStops(), members, teamRecords, clock);
    private final ResolveScheduleAccess access =
            new ResolveScheduleAccess(members, teamRecords, new InMemoryTeamDirectory());
    private final UpdateSharedSchedule update = new UpdateSharedSchedule(
            access,
            schedules,
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            members,
            clock,
            TeamScheduleChanges.none(),
            edits);
    private final EditSharedSchedule edit =
            new EditSharedSchedule(access, members, clock, teamRecords, TeamScheduleChanges.none(), edits);
    private final CreateSchedule create = new CreateSchedule(
            schedules,
            InMemoryScheduleCategoryOwnership.allowingAll(),
            com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories.NONE,
            edits);

    private final Schedule meeting = create.create(OWNER, meeting());

    @Test
    void recordsWhoCreatedTheSchedule() {
        assertThat(history.of(meeting.id())).singleElement().satisfies(entry -> {
            assertThat(entry.kind()).isEqualTo(ScheduleEditKind.CREATED);
            assertThat(entry.editorId()).isEqualTo(OWNER);
            assertThat(entry.at()).isEqualTo(NOW);
            assertThat(entry.changes()).isEmpty();
        });
    }

    @Test
    void recordsAnEditorsEditWithTheChangedFields() {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);

        update.update(EDITOR, meeting.id(), update("회의 4시로", null, null, null, null, null, null, null, null));

        ScheduleEditEntry latest = history.of(meeting.id()).get(0);
        assertThat(latest.kind()).isEqualTo(ScheduleEditKind.EDITED);
        assertThat(latest.editorId()).isEqualTo(EDITOR);
        assertThat(latest.changes())
                .containsExactly(new ScheduleEditChange(
                        ScheduleEditField.TITLE, ScheduleEditValue.title("주간 회의"), ScheduleEditValue.title("회의 4시로")));
    }

    @Test
    void recordsTheOwnersOwnEditsToo() {
        members.join(meeting.id(), VIEWER, ScheduleRole.VIEWER);

        update.update(OWNER, meeting.id(), update(null, "메모", null, null, null, "강남역", null, null, null));

        assertThat(history.of(meeting.id()).get(0).editorId()).isEqualTo(OWNER);
        assertThat(history.of(meeting.id()).get(0).changes())
                .extracting(ScheduleEditChange::field)
                .containsExactly(ScheduleEditField.LOCATION, ScheduleEditField.NOTES);
    }

    /** 알림만 바꾼 사람, 완료·하위 작업 체크는 기록이 아니다. */
    @Test
    void doesNotRecordRemindersOrChecks() {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
        steps.replace(meeting.id(), List.of(new ScheduleStep(UUID.randomUUID(), "자료 준비", 0, null)));

        update.update(EDITOR, meeting.id(), update(null, null, null, null, null, null, null, null, List.of(30)));
        edit.check(EDITOR, meeting.id(), ownerId -> {});
        edit.checkStep(
                EDITOR,
                meeting.id(),
                ownerId -> steps.setDone(
                        meeting.id(), steps.of(meeting.id()).get(0).id(), NOW));

        assertThat(history.of(meeting.id()))
                .extracting(ScheduleEditEntry::kind)
                .containsExactly(ScheduleEditKind.CREATED);
    }

    /** 혼자 쓰던 동안의 수정은 나중에 들어온 사람에게 보이면 안 된다 — 남기지 않는다. */
    @Test
    void doesNotRecordEditsWhileNobodyElseIsInTheSchedule() {
        update.update(OWNER, meeting.id(), update("혼자 고침", null, null, null, null, null, null, null, null));

        assertThat(history.of(meeting.id()))
                .extracting(ScheduleEditEntry::kind)
                .containsExactly(ScheduleEditKind.CREATED);
    }

    @Test
    void recordsAStepListChangeThroughTheSharedFrontDoor() {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);

        edit.editSteps(EDITOR, meeting.id(), ownerId -> {
            steps.replace(meeting.id(), List.of(new ScheduleStep(UUID.randomUUID(), "회의실 예약", 0, null)));
            return null;
        });

        ScheduleEditChange change = history.of(meeting.id()).get(0).changes().get(0);
        assertThat(change.field()).isEqualTo(ScheduleEditField.STEPS);
        assertThat(change.before().stepTitles()).isEmpty();
        assertThat(change.after().stepTitles()).containsExactly("회의실 예약");
    }

    @Test
    void recordsNothingWhenTheEditIsRefused() {
        members.join(meeting.id(), VIEWER, ScheduleRole.VIEWER);

        assertThatThrownBy(() -> update.update(
                        VIEWER, meeting.id(), update("몰래", null, null, null, null, null, null, null, null)))
                .isInstanceOf(RuntimeException.class);

        assertThat(history.of(meeting.id())).hasSize(1);
    }

    @Test
    void recordsAOneOccurrenceEditAsTheOccurrencesExceptionBeforeAndAfter() {
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
        LocalDate date = LocalDate.of(2026, 10, 19);
        OffsetDateTime movedTo = OffsetDateTime.parse("2026-10-19T15:00:00+09:00");
        OccurrenceOverride moved = OccurrenceOverride.of(date, movedTo, movedTo.plusHours(1), false, null, "카페");

        edit.editOccurrence(
                EDITOR,
                meeting.id(),
                date,
                java.time.ZoneId.of("Asia/Seoul"),
                ownerId -> new ScheduleOccurrenceOverrides.Written(
                        meeting, Optional.empty(), OccurrenceOverrides.of(List.of(moved))));

        ScheduleEditChange change = history.of(meeting.id()).get(0).changes().get(0);
        assertThat(change.field()).isEqualTo(ScheduleEditField.OCCURRENCE);
        assertThat(change.before().occurrenceDate()).isEqualTo(date);
        assertThat(change.before().startAt()).isNull();
        assertThat(change.after().startAt()).isEqualTo(movedTo);
        assertThat(change.after().location()).isEqualTo("카페");
    }

    /** "이 회차부터" 나눈 뒷부분은 앞의 기록을 이어 받고, 뒷부분에서 바꾼 것이 한 줄 더해진다. */
    @Test
    void carriesTheHistoryOverToTheTailOfASplitSeries() {
        Schedule weekly = schedules.save(meeting.applying(
                update(null, null, null, null, null, null, ScheduleRecurrence.WEEKLY, List.of(), null)));
        members.join(meeting.id(), EDITOR, ScheduleRole.EDITOR);
        Schedule ended = weekly.applying(new com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate(
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                false,
                null,
                null,
                null,
                null,
                null,
                weekly.startAt().plusWeeks(2),
                false,
                null,
                false));
        Schedule tail = schedules.save(Schedule.create(OWNER, meeting())
                .applying(update("새 회의", null, null, null, null, null, ScheduleRecurrence.WEEKLY, List.of(), null)));
        Schedule unchangedTail = tail.applying(update("주간 회의", null, null, null, null, null, null, null, null));

        edit.splitSeries(
                EDITOR,
                meeting.id(),
                update("새 회의", null, null, null, null, null, null, null, null),
                (ownerId, part) -> new ScheduleSeriesSplits.Split(
                        Optional.of(schedules.save(ended)), tail, unchangedTail, LocalDate.of(2026, 10, 26)));

        assertThat(history.of(meeting.id()).get(0).changes())
                .extracting(ScheduleEditChange::field)
                .containsExactly(ScheduleEditField.RECURRENCE);
        List<ScheduleEditEntry> tailHistory = history.of(tail.id());
        assertThat(tailHistory)
                .extracting(ScheduleEditEntry::kind)
                .containsExactly(ScheduleEditKind.EDITED, ScheduleEditKind.CREATED);
        assertThat(tailHistory.get(0).changes())
                .extracting(ScheduleEditChange::field)
                .containsExactly(ScheduleEditField.TITLE);
    }

    @Test
    void hidesChangesToFieldsTheOwnerHidFromTheReader() {
        ScheduleEditEntry entry = ScheduleEditEntry.edited(
                meeting.id(),
                OWNER,
                NOW,
                List.of(
                        new ScheduleEditChange(ScheduleEditField.NOTES, null, null),
                        new ScheduleEditChange(ScheduleEditField.LOCATION, null, ScheduleEditValue.location("강남역")),
                        new ScheduleEditChange(
                                ScheduleEditField.TITLE, ScheduleEditValue.title("a"), ScheduleEditValue.title("b"))));

        assertThat(entry.seenWith(HiddenFields.of(List.of(HiddenField.MEMO, HiddenField.LOCATION)))
                        .orElseThrow()
                        .changes())
                .extracting(ScheduleEditChange::field)
                .containsExactly(ScheduleEditField.TITLE);
        assertThat(ScheduleEditEntry.edited(
                                meeting.id(),
                                OWNER,
                                NOW,
                                List.of(new ScheduleEditChange(ScheduleEditField.NOTES, null, null)))
                        .seenWith(HiddenFields.of(List.of(HiddenField.MEMO))))
                .isEmpty();
    }

    @Test
    void refusesStrangersLikeTheScheduleDetail() {
        ListScheduleEditHistory list = new ListScheduleEditHistory(access, members, history);

        assertThatThrownBy(() -> list.list(UUID.randomUUID(), meeting.id(), null, 20))
                .isInstanceOf(ScheduleNotFoundException.class);
    }
}
