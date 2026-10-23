package com.jaeychoi.omnime.domain.schedule.history;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Supplier;

import com.jaeychoi.omnime.domain.schedule.course.CourseStops;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleSeriesSplits;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleMembers;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.TeamScheduleRecords;

/**
 * 수정 기록을 남긴다(기획 2026-10-09). 고치는 길이 여럿이라(앱의 수정·회차 바꾸기·하위 작업·코스, AI 제안 반영, 모임 일정 성격 바꾸기) 각
 * 길이 고치는 일을 {@link #around}로 감싼다 — 고치기 전과 뒤의 모습({@link ScheduleEditSnapshot})을 떠서 바뀐 칸이 있을 때만 한 줄을
 * 남긴다. 그래서 체크·알림·종류·색만 바꾼 수정은 기록이 되지 않는다.
 *
 * <p><b>함께 보는 일정일 때만 남긴다</b> — 모임 일정이거나 함께하는 사람이 있는 일정. 혼자 쓰던 동안의 수정이 나중에 들어온 사람에게 앞뒤 값째
 * 보이면 안 된다. 만든 줄({@link #created})은 혼자 쓰는 일정에도 남긴다 — 값이 없고, 나중에 함께 보게 되면 기록의 첫 줄이 된다.
 *
 * <p>소유자의 수정도 남긴다. 고친 사람이 누구든 {@code editorId}에 적고, 읽기와 고치기는 소유자의 일정({@code ownerId})으로 한다.
 */
public class RecordScheduleEdit {

    private final ScheduleEditHistory history;
    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;
    private final CourseStops courses;
    private final ScheduleMembers members;
    private final TeamScheduleRecords teamRecords;
    private final Clock clock;

    public RecordScheduleEdit(
            ScheduleEditHistory history,
            ScheduleRepository schedules,
            ScheduleSteps steps,
            CourseStops courses,
            ScheduleMembers members,
            TeamScheduleRecords teamRecords,
            Clock clock) {
        this.history = history;
        this.schedules = schedules;
        this.steps = steps;
        this.courses = courses;
        this.members = members;
        this.teamRecords = teamRecords;
        this.clock = clock;
    }

    /** 기록을 남기지 않는다(기록을 모르는 조립·시험). */
    public static RecordScheduleEdit none() {
        return new RecordScheduleEdit(ScheduleEditHistory.NONE, null, null, null, null, null, Clock.systemUTC());
    }

    /** 만들었다. 혼자 쓰는 일정에도 남긴다. */
    public void created(Schedule schedule) {
        history.append(ScheduleEditEntry.created(schedule.id(), schedule.userId(), clock.instant()));
    }

    /** {@link #created}를 여럿에 — 묶음 저장이 한 번에 남긴다. */
    public void createdAll(List<Schedule> schedules) {
        Instant at = clock.instant();
        history.appendAll(schedules.stream()
                .map(schedule -> ScheduleEditEntry.created(schedule.id(), schedule.userId(), at))
                .toList());
    }

    /**
     * 고치는 일을 감싼다. 함께 보는 일정이 아니면 그대로 부르기만 한다. 고치는 일이 던지면 아무것도 남기지 않는다.
     *
     * @param ownerId 일정의 소유자 — 고치기 전과 뒤를 이 사람의 일정으로 읽는다
     */
    public <T> T around(UUID editorId, UUID scheduleId, UUID ownerId, Supplier<T> action) {
        if (history == ScheduleEditHistory.NONE || !tracked(scheduleId)) {
            return action.get();
        }
        Optional<ScheduleEditSnapshot> before = snapshotOf(scheduleId, ownerId);
        T result = action.get();
        Optional<ScheduleEditSnapshot> after = snapshotOf(scheduleId, ownerId);
        if (before.isPresent() && after.isPresent()) {
            append(scheduleId, editorId, before.get().changesTo(after.get()));
        }
        return result;
    }

    /** 돌려줄 것이 없는 {@link #around}. */
    public void run(UUID editorId, UUID scheduleId, UUID ownerId, Runnable action) {
        around(editorId, scheduleId, ownerId, () -> {
            action.run();
            return null;
        });
    }

    /**
     * 회차 하나를 바꿨다 — 그 회차의 예외가 {@code previous}에서 {@code next}로. 같으면 남기지 않는다.
     *
     * @param date 회차의 원래 날짜
     */
    public void occurrenceChanged(
            UUID editorId,
            UUID scheduleId,
            LocalDate date,
            Optional<OccurrenceOverride> previous,
            Optional<OccurrenceOverride> next) {
        if (history == ScheduleEditHistory.NONE || Objects.equals(previous, next) || !tracked(scheduleId)) {
            return;
        }
        append(
                scheduleId,
                editorId,
                List.of(new ScheduleEditChange(
                        ScheduleEditField.OCCURRENCE,
                        ScheduleEditValue.occurrence(date, previous.orElse(null)),
                        ScheduleEditValue.occurrence(date, next.orElse(null)))));
    }

    /**
     * 계열을 나눈다("이 회차부터"). 앞부분은 바뀐 끝(반복 끝)을 남긴다. 뒷부분이 새 일정이면 앞의 기록을 먼저 이어 받고, 나누지 않았으면 가졌을
     * 모습({@link ScheduleSeriesSplits.Split#unchanged()})과 견준 한 줄이 더해진다 — 뒷부분에서 무엇을 바꿨는지가 그 줄이다. 첫 회차에서
     * 나눴으면 계열 자체를 고친 것이라 {@link #around}와 같다.
     */
    public ScheduleSeriesSplits.Split split(
            UUID editorId, UUID scheduleId, UUID ownerId, Supplier<ScheduleSeriesSplits.Split> action) {
        if (history == ScheduleEditHistory.NONE || !tracked(scheduleId)) {
            return action.get();
        }
        Optional<ScheduleEditSnapshot> before = snapshotOf(scheduleId, ownerId);
        ScheduleSeriesSplits.Split result = action.get();
        Schedule tail = result.next();
        if (!tail.id().equals(scheduleId)) {
            history.copy(scheduleId, tail.id());
            snapshotOf(tail.id(), ownerId)
                    .ifPresent(now -> append(
                            tail.id(),
                            editorId,
                            new ScheduleEditSnapshot(
                                            result.unchanged(), now.categoryType(), now.stepTitles(), now.course())
                                    .changesTo(now)));
        }
        Optional<ScheduleEditSnapshot> after = snapshotOf(scheduleId, ownerId);
        if (before.isPresent() && after.isPresent()) {
            append(scheduleId, editorId, before.get().changesTo(after.get()));
        }
        return result;
    }

    /** 모임 일정의 "참여자도 수정할 수 있어요"를 바꿨다. 모임 일정이라 늘 함께 보는 일정이다. 같으면 남기지 않는다. */
    public void participantsCanEditChanged(UUID editorId, UUID scheduleId, boolean before, boolean after) {
        if (history == ScheduleEditHistory.NONE || before == after) {
            return;
        }
        append(
                scheduleId,
                editorId,
                List.of(new ScheduleEditChange(
                        ScheduleEditField.PARTICIPANTS_CAN_EDIT,
                        ScheduleEditValue.participantsCanEdit(before),
                        ScheduleEditValue.participantsCanEdit(after))));
    }

    private void append(UUID scheduleId, UUID editorId, List<ScheduleEditChange> changes) {
        if (!changes.isEmpty()) {
            history.append(ScheduleEditEntry.edited(scheduleId, editorId, clock.instant(), changes));
        }
    }

    /** 함께 보는 일정인가 — 모임 일정이거나 함께하는 사람이 있다. */
    private boolean tracked(UUID scheduleId) {
        return teamRecords.teamOf(scheduleId).isPresent()
                || members.countsOf(List.of(scheduleId)).getOrDefault(scheduleId, 0) > 0;
    }

    private Optional<ScheduleEditSnapshot> snapshotOf(UUID scheduleId, UUID ownerId) {
        return schedules
                .findByIdAndUserId(scheduleId, ownerId)
                .map(schedule -> ScheduleEditSnapshot.of(
                        schedule,
                        members.ownerCategoryTypesOf(List.of(scheduleId)).get(scheduleId),
                        steps.of(scheduleId),
                        courses.of(scheduleId)));
    }
}
