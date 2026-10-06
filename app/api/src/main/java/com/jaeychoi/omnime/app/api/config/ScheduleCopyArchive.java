package com.jaeychoi.omnime.app.api.config;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.domain.category.ScheduleCategory;
import com.jaeychoi.omnime.domain.category.ScheduleCategoryRepository;
import com.jaeychoi.omnime.domain.interpretation.ai.UserTimezoneResolver;
import com.jaeychoi.omnime.domain.interpretation.proposal.exception.ScheduleTargetGoneException;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledSchedule;
import com.jaeychoi.omnime.domain.interpretation.proposal.undo.CancelledScheduleArchive;
import com.jaeychoi.omnime.domain.schedule.course.CourseStop;
import com.jaeychoi.omnime.domain.schedule.course.CourseStops;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleNotFoundException;
import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleOrigin;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleSource;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleStatus;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.RestoreOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleCompletions;
import com.jaeychoi.omnime.domain.schedule.port.ScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStep;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleStepChecks;
import com.jaeychoi.omnime.domain.schedule.step.ScheduleSteps;
import com.jaeychoi.omnime.domain.schedule.team.reconfirm.TeamScheduleChanges;
import com.jaeychoi.omnime.support.common.UuidV7;

import lombok.RequiredArgsConstructor;

/**
 * 제안으로 지울 일정의 사본을 뜨고, 그 사본으로 일정을 되살린다. 두 도메인을 함께 아는 곳이 {@code app:api}뿐이라
 * 여기에 둔다.
 *
 * <p><b>다시 만들 때 필요한 것을 전부 담는다</b> — 제목·설명·시각·종일·시간대·장소·색·종류·출처(어느 해석, 어느
 * 대화)·알림·반복(주기·요일·종료·기념일 해·회차)·하위 작업(해낸 때까지)·완료 기록. 빠진 것이 있으면 되돌린 일정이
 * 지운 일정과 달라져, 사용자는 되돌리기를 믿지 않게 된다.
 *
 * <p><b>담지 않는 것</b>은 새 id와 외부 캘린더 짝이다. 짝을 옮기면 기기 캘린더에서 지워진 이벤트를 가리키게 된다 —
 * 앱의 동기화가 새 일정을 다시 내보낸다. 그 사이 종류가 지워졌으면 종류 없이 되살린다.
 *
 * <p>사본은 JSON이고 시각은 ISO-8601 문자열이다 — 오프셋이 그대로 남고, 저장된 사본이 코드보다 오래 살아도 읽힌다.
 *
 * <p><b>반복 계열의 회차 예외와 하위 작업 회차 체크도 담는다</b>(선택 칸 — 이 칸이 생기기 전의 사본은 빈 값으로 읽는다).
 *
 * <p><b>"이번 회차만" 지운 것의 사본은 모양이 다르다</b> — {@code {"kind":"occurrence","date":…,"previous":null|{…}}}. 계열은
 * 지우지 않았으니 그 회차의 예외가 지우기 전에 어땠는지(없음·옮김·이름·이미 지움)만 남기고, 되돌리면 그 모습으로 돌려놓는다.
 * 되살린 일정 id는 원래 id다.
 */
@RequiredArgsConstructor
final class ScheduleCopyArchive implements CancelledScheduleArchive {

    /** 완료 기록을 모두 읽기 위한 가장 이른 날. 일정이 이보다 앞설 수 없다(기념일 해 하한과 같다). */
    private static final LocalDate EARLIEST = LocalDate.of(1900, 1, 1);

    private static final ObjectMapper JSON = new ObjectMapper();

    private final ScheduleRepository schedules;
    private final ScheduleSteps steps;
    private final ScheduleCompletions completions;
    private final ScheduleCategoryRepository categories;
    private final Clock clock;
    private final ScheduleOccurrenceOverrides occurrenceOverrides;
    private final ScheduleStepChecks stepChecks;
    private final RestoreOccurrence restoreOccurrence;
    private final UserTimezoneResolver timezones;
    /** 여정의 코스. 되살릴 때 새 일정에 다시 적는다(적은 때도 그대로라 차례가 같다). */
    private final CourseStops courseStops;
    /** 되살린 회차가 모임 일정의 것이면 손으로 원래대로 돌린 것처럼 다시 묻는다. */
    private final TeamScheduleChanges teamChanges;

    /** 모임 일정을 모르는 조립. */
    ScheduleCopyArchive(
            ScheduleRepository schedules,
            ScheduleSteps steps,
            ScheduleCompletions completions,
            ScheduleCategoryRepository categories,
            Clock clock,
            ScheduleOccurrenceOverrides occurrenceOverrides,
            ScheduleStepChecks stepChecks,
            RestoreOccurrence restoreOccurrence,
            UserTimezoneResolver timezones,
            CourseStops courseStops) {
        this(
                schedules,
                steps,
                completions,
                categories,
                clock,
                occurrenceOverrides,
                stepChecks,
                restoreOccurrence,
                timezones,
                courseStops,
                TeamScheduleChanges.none());
    }

    @Override
    public CancelledSchedule copyOf(UUID userId, UUID scheduleId) {
        Schedule schedule = schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(
                        () -> new ScheduleTargetGoneException(scheduleId, new ScheduleNotFoundException(scheduleId)));
        List<StepCopy> stepCopies = steps.of(scheduleId).stream()
                .map(step -> new StepCopy(step.title(), textOf(step.doneAt())))
                .toList();
        List<String> completed = completions.datesSince(scheduleId, EARLIEST).stream()
                .map(LocalDate::toString)
                .toList();
        List<OverrideCopy> overrides = occurrenceOverrides.of(scheduleId).all().stream()
                .map(OverrideCopy::of)
                .toList();
        List<StepCheckCopy> checks = stepCheckCopiesOf(scheduleId);
        List<CourseCopy> courses =
                courseStops.of(scheduleId).stream().map(CourseCopy::of).toList();
        return new CancelledSchedule(
                scheduleId,
                write(ScheduleCopy.of(schedule, stepCopies, completed, overrides, checks)
                        .withCourseStops(courses)));
    }

    /** 반복 일정의 회차 체크. 줄 id는 되살릴 때 새로 나오므로 줄의 차례로 잇는다. */
    private List<StepCheckCopy> stepCheckCopiesOf(UUID scheduleId) {
        List<UUID> order = steps.of(scheduleId).stream().map(ScheduleStep::id).toList();
        return stepChecks.allOf(scheduleId).stream()
                .filter(check -> order.contains(check.stepId()))
                .map(check -> new StepCheckCopy(
                        order.indexOf(check.stepId()), check.occurrenceDate().toString(), textOf(check.doneAt())))
                .toList();
    }

    /**
     * "이번 회차만" 지우기 직전의 사본 — 그 회차의 예외가 어땠는지. 반복이 아닌 일정이면 계열 사본과 같다(그 일정 자체를 지우는
     * 길로 간다).
     */
    @Override
    public CancelledSchedule copyOfOccurrence(UUID userId, UUID scheduleId, LocalDate occurrenceDate) {
        Schedule schedule = schedules
                .findByIdAndUserId(scheduleId, userId)
                .orElseThrow(
                        () -> new ScheduleTargetGoneException(scheduleId, new ScheduleNotFoundException(scheduleId)));
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            return copyOf(userId, scheduleId);
        }
        OverrideCopy previous = occurrenceOverrides
                .of(scheduleId)
                .on(occurrenceDate)
                .map(OverrideCopy::of)
                .orElse(null);
        return new CancelledSchedule(
                scheduleId, write(new OccurrenceCopy(OCCURRENCE, occurrenceDate.toString(), previous)));
    }

    @Override
    public UUID restore(UUID userId, CancelledSchedule cancelled) {
        if (isOccurrenceCopy(cancelled.copy())) {
            return restoreOccurrence(userId, cancelled.scheduleId(), readOccurrence(cancelled.copy()));
        }
        ScheduleCopy copy = read(cancelled.copy());
        Set<UUID> ownedCategories = categories.findAllByUserId(userId).stream()
                .map(ScheduleCategory::id)
                .collect(Collectors.toSet());
        Schedule restored = schedules.save(copy.toSchedule(userId, ownedCategories));
        steps.replace(
                restored.id(),
                IntStream.range(0, copy.steps().size())
                        .mapToObj(index -> copy.steps().get(index).toStep(index))
                        .toList());
        Instant completedAt = clock.instant();
        copy.completedOn().forEach(day -> completions.complete(restored.id(), LocalDate.parse(day), completedAt));
        restoreOverridesAndChecks(userId, restored.id(), copy);
        if (!copy.courseStops().isEmpty()) {
            courseStops.add(
                    restored.id(),
                    copy.courseStops().stream().map(CourseCopy::toStop).toList());
        }
        return restored.id();
    }

    /** 계열의 회차 예외와 하위 작업 회차 체크를 새 id의 계열에 되살린다. 줄은 차례로 잇는다. */
    private void restoreOverridesAndChecks(UUID userId, UUID restoredId, ScheduleCopy copy) {
        for (OverrideCopy override : copy.overrides()) {
            OccurrenceOverride value = override.toOverride();
            occurrenceOverrides.write(restoredId, userId, value.date(), (schedule, current) -> Optional.of(value));
        }
        if (copy.stepChecks().isEmpty()) {
            return;
        }
        List<ScheduleStep> restoredSteps = steps.of(restoredId);
        for (StepCheckCopy check : copy.stepChecks()) {
            if (check.step() >= 0 && check.step() < restoredSteps.size()) {
                stepChecks.check(
                        restoredId,
                        restoredSteps.get(check.step()).id(),
                        LocalDate.parse(check.date()),
                        timeOf(check.doneAt()).toInstant());
            }
        }
    }

    /**
     * 그 회차의 예외를 사본대로 돌려놓는다 — 없었으면 예외를 없애고, 있었으면 그 값으로 덮는다. 계열이 그사이 지워졌거나
     * 규칙이 바뀌어 날짜가 회차가 아니면 되살리지 못한다(실패).
     */
    private UUID restoreOccurrence(UUID userId, UUID scheduleId, OccurrenceCopy copy) {
        LocalDate date = LocalDate.parse(copy.date());
        ZoneId zone = timezones.timezoneOf(userId);
        ScheduleOccurrenceOverrides.Written written = restoreOccurrence.restoreTo(
                userId, scheduleId, date, Optional.ofNullable(copy.previous()).map(OverrideCopy::toOverride), zone);
        // 모임 일정이면 앱의 "원래대로"와 같이 그 회차를 다시 묻는다(되돌리는 사람은 일정 주인이다).
        teamChanges.occurrenceChanged(userId, written, date, zone);
        return scheduleId;
    }

    private static final String OCCURRENCE = "occurrence";

    private static boolean isOccurrenceCopy(String json) {
        try {
            return OCCURRENCE.equals(JSON.readTree(json).path("kind").asText(null));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not read a schedule copy", e);
        }
    }

    private static OccurrenceCopy readOccurrence(String json) {
        try {
            return JSON.readValue(json, OccurrenceCopy.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not read an occurrence copy", e);
        }
    }

    private static String write(Object copy) {
        try {
            return JSON.writeValueAsString(copy);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not write a schedule copy", e);
        }
    }

    private static ScheduleCopy read(String json) {
        try {
            return JSON.readValue(json, ScheduleCopy.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("could not read a schedule copy", e);
        }
    }

    private static String textOf(Object value) {
        return value == null ? null : value.toString();
    }

    private static OffsetDateTime timeOf(String value) {
        return value == null ? null : OffsetDateTime.parse(value);
    }

    /** 사본의 모양. 도메인 레코드를 그대로 쓰지 않는 이유는 저장된 사본이 코드보다 오래 살기 때문이다. */
    record ScheduleCopy(
            String title,
            String description,
            String startAt,
            String endAt,
            boolean allDay,
            String timezone,
            String location,
            String color,
            UUID categoryId,
            String source,
            UUID interpretationId,
            String originPlatform,
            String originRoomId,
            String originChannelName,
            String originMessageId,
            List<Integer> reminderMinutesBefore,
            String recurrence,
            String recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            List<StepCopy> steps,
            List<String> completedOn,
            List<OverrideCopy> overrides,
            List<StepCheckCopy> stepChecks,
            List<CourseCopy> courseStops) {

        ScheduleCopy {
            reminderMinutesBefore = reminderMinutesBefore == null ? List.of() : reminderMinutesBefore;
            recurrenceWeekdays = recurrenceWeekdays == null ? List.of() : recurrenceWeekdays;
            milestoneDays = milestoneDays == null ? List.of() : milestoneDays;
            steps = steps == null ? List.of() : steps;
            completedOn = completedOn == null ? List.of() : completedOn;
            overrides = overrides == null ? List.of() : overrides;
            stepChecks = stepChecks == null ? List.of() : stepChecks;
            courseStops = courseStops == null ? List.of() : courseStops;
        }

        ScheduleCopy withCourseStops(List<CourseCopy> courseStops) {
            return new ScheduleCopy(
                    title,
                    description,
                    startAt,
                    endAt,
                    allDay,
                    timezone,
                    location,
                    color,
                    categoryId,
                    source,
                    interpretationId,
                    originPlatform,
                    originRoomId,
                    originChannelName,
                    originMessageId,
                    reminderMinutesBefore,
                    recurrence,
                    recurrenceEndAt,
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays,
                    steps,
                    completedOn,
                    overrides,
                    stepChecks,
                    courseStops);
        }

        static ScheduleCopy of(Schedule schedule, List<StepCopy> steps, List<String> completedOn) {
            return of(schedule, steps, completedOn, List.of(), List.of());
        }

        static ScheduleCopy of(
                Schedule schedule,
                List<StepCopy> steps,
                List<String> completedOn,
                List<OverrideCopy> overrides,
                List<StepCheckCopy> stepChecks) {
            ScheduleOrigin origin = schedule.origin() == null ? ScheduleOrigin.none() : schedule.origin();
            return new ScheduleCopy(
                    schedule.title(),
                    schedule.description(),
                    textOf(schedule.startAt()),
                    textOf(schedule.endAt()),
                    schedule.allDay(),
                    schedule.timezone().getId(),
                    schedule.location(),
                    schedule.color(),
                    schedule.categoryId(),
                    schedule.source().name(),
                    schedule.interpretationId(),
                    origin.platform(),
                    origin.roomId(),
                    origin.channelName(),
                    origin.externalMessageId(),
                    schedule.reminderMinutesBeforeList(),
                    schedule.recurrence().name(),
                    textOf(schedule.recurrenceEndAt()),
                    schedule.recurrenceWeekdays(),
                    schedule.anniversarySinceYear(),
                    schedule.milestoneDays(),
                    steps,
                    completedOn,
                    overrides,
                    stepChecks,
                    List.of());
        }

        /** 새 id로 다시 만든다. 지워진 종류는 비우고, 외부 캘린더 짝은 두지 않는다. */
        Schedule toSchedule(UUID userId, Set<UUID> ownedCategories) {
            return new Schedule(
                    UuidV7.generate(),
                    userId,
                    title,
                    description,
                    timeOf(startAt),
                    timeOf(endAt),
                    allDay,
                    ZoneId.of(timezone),
                    location,
                    color,
                    categoryId != null && ownedCategories.contains(categoryId) ? categoryId : null,
                    source == null ? ScheduleSource.MANUAL : ScheduleSource.valueOf(source),
                    interpretationId,
                    new ScheduleOrigin(originPlatform, originRoomId, originChannelName, originMessageId),
                    ExternalCalendarLink.none(),
                    ScheduleStatus.ACTIVE,
                    reminderMinutesBefore,
                    recurrence == null ? ScheduleRecurrence.NONE : ScheduleRecurrence.valueOf(recurrence),
                    timeOf(recurrenceEndAt),
                    recurrenceWeekdays,
                    anniversarySinceYear,
                    milestoneDays);
        }
    }

    /** 회차 예외 하나. 시각은 ISO-8601 문자열이다. */
    record OverrideCopy(
            String date,
            boolean cancelled,
            String startAt,
            String endAt,
            Boolean allDay,
            String title,
            String location) {

        static OverrideCopy of(OccurrenceOverride override) {
            return new OverrideCopy(
                    override.date().toString(),
                    override.cancelled(),
                    textOf(override.startAt()),
                    textOf(override.endAt()),
                    override.allDay(),
                    override.title(),
                    override.location());
        }

        OccurrenceOverride toOverride() {
            return new OccurrenceOverride(
                    LocalDate.parse(date), cancelled, timeOf(startAt), timeOf(endAt), allDay, title, location);
        }
    }

    /** 하위 작업 회차 체크 하나. {@code step}은 줄의 차례다 — 되살리면 줄 id가 새로 나온다. */
    record StepCheckCopy(int step, String date, String doneAt) {}

    /** "이번 회차만" 지운 것의 사본. {@code previous}가 비었으면 그 회차에 예외가 없었다. */
    record OccurrenceCopy(String kind, String date, OverrideCopy previous) {}

    /** 하위 작업 한 줄. 해낸 때가 있으면 해낸 줄이다. */
    /** 코스 한 줄의 사본. 되살릴 때 새 id를 받고, 적은 때는 그대로라 같은 시각·시간 미정 줄의 차례가 유지된다. */
    record CourseCopy(String day, String time, String title, String location, String memo, String createdAt) {

        static CourseCopy of(CourseStop stop) {
            return new CourseCopy(
                    stop.day().toString(),
                    stop.time() == null ? null : stop.time().toString(),
                    stop.title(),
                    stop.location(),
                    stop.memo(),
                    textOf(stop.createdAt()));
        }

        CourseStop toStop() {
            return new CourseStop(
                    UuidV7.generate(),
                    LocalDate.parse(day),
                    time == null ? null : LocalTime.parse(time),
                    title,
                    location,
                    memo,
                    timeOf(createdAt));
        }
    }

    record StepCopy(String title, String doneAt) {

        ScheduleStep toStep(int sortOrder) {
            return new ScheduleStep(UuidV7.generate(), title, sortOrder, timeOf(doneAt));
        }
    }
}
