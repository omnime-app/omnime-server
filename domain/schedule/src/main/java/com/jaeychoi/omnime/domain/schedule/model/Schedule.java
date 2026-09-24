package com.jaeychoi.omnime.domain.schedule.model;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidAnniversarySinceYearException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidMilestoneDaysException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceEndAtException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidRecurrenceWeekdaysException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidReminderOffsetException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTitleException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidTimezoneException;
import com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleEndAtRequiredException;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 확정된 일정. AI가 해석한 제안({@code ScheduleDraft})과는 별도 타입이다.
 *
 * <p>id는 UUIDv7이다. 값 자체가 생성 시각순으로 정렬되어 인덱스 삽입이 한쪽 끝에 모인다. 다만 그
 * 순서는 <b>생성 시각</b>이지 일정 시각이 아니므로, 목록 정렬에는 여전히 {@code startAt}을 쓴다.
 *
 * <p>{@code recurrence}는 규칙만 담는다. 개별 회차로 펼치는 일은 클라이언트가 하고, 서버는 계열을
 * 한 행으로 유지한다. {@code recurrenceEndAt}이 {@code null}이면 끝나지 않는 계열이다.
 */
public record Schedule(
        UUID id,
        UUID userId,
        String title,
        String description,
        OffsetDateTime startAt,
        OffsetDateTime endAt,
        boolean allDay,
        ZoneId timezone,
        String location,
        String color,
        UUID categoryId,
        ScheduleSource source,
        UUID interpretationId,
        ScheduleOrigin origin,
        ExternalCalendarLink externalCalendar,
        ScheduleStatus status,
        List<Integer> reminderMinutesBeforeList,
        ScheduleRecurrence recurrence,
        OffsetDateTime recurrenceEndAt,
        List<Integer> recurrenceWeekdays,
        Integer anniversarySinceYear,
        List<Integer> milestoneDays) {

    /**
     * 요일을 고르지 않은 매주 반복은 <b>시작일의 요일</b>로 읽는다. 지금까지의 동작이 그것이고,
     * 비어 있는 것이 곧 그 뜻이다 — 값을 지어내 채우면 사용자가 고른 적 없는 요일이 저장된다.
     */
    private static List<Integer> normalizeWeekdays(List<Integer> weekdays) {
        if (weekdays == null || weekdays.isEmpty()) {
            return List.of();
        }
        List<Integer> normalized = weekdays.stream().distinct().sorted().toList();
        if (normalized.stream().anyMatch(day -> day == null || day < 1 || day > 7)) {
            throw new InvalidRecurrenceWeekdaysException(weekdays);
        }
        return normalized;
    }

    /**
     * 처음 날부터 센 회차들(100·200·1000일). <b>같은 간격이 아니라 어떤 반복 규칙으로도 떨어지지
     * 않는다</b> — 그래서 반복이 아니라 목록이다. 날을 계산하는 일은 클라이언트가 한다.
     */
    private static List<Integer> normalizeMilestones(List<Integer> days) {
        if (days == null || days.isEmpty()) {
            return List.of();
        }
        List<Integer> normalized = days.stream().distinct().sorted().toList();
        if (normalized.size() > MAX_MILESTONES
                || normalized.stream().anyMatch(day -> day == null || day < 1 || day > MAX_MILESTONE_DAY)) {
            throw new InvalidMilestoneDaysException(days);
        }
        return normalized;
    }

    /**
     * 기념일을 세기 시작한 해. DB의 CHECK와 같은 범위(1900~2999)다 — 여기서 막지 않으면 저장에서 제약 위반이 나고,
     * 그것은 입력이 틀린 것인데도 "충돌"(409)로 나간다.
     */
    private static Integer validatedSinceYear(Integer year) {
        if (year != null && (year < MIN_SINCE_YEAR || year > MAX_SINCE_YEAR)) {
            throw new InvalidAnniversarySinceYearException(year);
        }
        return year;
    }

    private static final int MIN_SINCE_YEAR = 1900;
    private static final int MAX_SINCE_YEAR = 2999;

    /** 고를 수 있는 회차 수. 스무 개면 그것은 기념일이 아니라 달력을 채우는 일이다. */
    private static final int MAX_MILESTONES = 20;

    /** 회차 하나의 상한(약 137년). 물리적으로 말이 되는 범위를 벗어난 값을 거른다. */
    private static final int MAX_MILESTONE_DAY = 50_000;

    /** 제목이 담기는 컬럼의 폭({@code VARCHAR(255)}). 여기서 막지 않으면 DB가 쓰기를 거절한다. */
    private static final int MAX_TITLE_LENGTH = 255;

    /**
     * 미리 알림 오프셋의 상한(1년). 기기 알림 하나를 예약하는 값이라 물리적으로 말이 되는 범위를
     * 벗어나면 안 된다 — 상한이 없으면 {@code Integer.MAX_VALUE}분(약 4,084년)이 그대로 저장되고,
     * 앱은 그것으로 실제 알림을 건다. 넉넉하게 잡은 이유는 이 값의 역할이 쓸모를 재는 것이 아니라
     * 터무니없는 값을 걸러내는 것이기 때문이다.
     */
    private static final int MAX_REMINDER_MINUTES_BEFORE = 365 * 24 * 60;

    /**
     * 시작 <b>뒤</b>로 얼마나 늦게까지 울릴 수 있나(하루). 음수 오프셋이 그 자리다.
     *
     * <p><b>하루 종일 일정은 자정에 시작한다.</b> 그래서 "그날 아침 7시"는 시작보다 420분 뒤이고,
     * "몇 분 전"으로는 그날 안의 어떤 시각도 가리킬 수 없다 — 7시간 전은 전날 오후 5시다. 자정에
     * 울리는 알림은 아무에게도 쓸모가 없어, 종일 일정은 시각으로 고르고 그 값이 음수로 담긴다.
     *
     * <p>하루로 끊는 까닭은 그것이 이 값의 쓰임 전부라서다. 자정에서 하루를 넘어가면 이미 그날이
     * 아니고, 그것은 다음 회차가 맡을 일이다.
     */
    private static final int MAX_REMINDER_MINUTES_AFTER = 24 * 60;

    public Schedule {
        title = validatedTitle(title);
        reminderMinutesBeforeList = normalizeReminders(reminderMinutesBeforeList);
        recurrence = recurrence == null ? ScheduleRecurrence.NONE : recurrence;
        // 반복하지 않는 일정에 반복 종료 시각은 뜻이 없다. 남겨 두면 반복을 껐는데도 "언제까지"가
        // 화면에 남고, 다시 켜는 순간 사용자가 지운 적 없는 옛 종료일이 되살아난다.
        recurrenceEndAt = recurrence == ScheduleRecurrence.NONE ? null : recurrenceEndAt;
        // 매주가 아니면 고를 요일이 없다. 남겨 두면 매일로 바꿨다가 매주로 되돌린 사람에게 지운 적
        // 없는 옛 요일이 되살아난다 — recurrenceEndAt을 지우는 것과 같은 까닭이다.
        recurrenceWeekdays =
                recurrence == ScheduleRecurrence.WEEKLY ? normalizeWeekdays(recurrenceWeekdays) : List.of();
        // 기념일이 세는 방식은 둘이고, 서로의 칸을 쓰지 않는다. "해마다"는 매년 반복이고 "며칠째"는
        // 반복이 아니다 — 한 칸에 섞으면 며칠째를 넣을 자리가 없다.
        anniversarySinceYear =
                recurrence == ScheduleRecurrence.YEARLY ? validatedSinceYear(anniversarySinceYear) : null;
        milestoneDays = recurrence == ScheduleRecurrence.NONE ? normalizeMilestones(milestoneDays) : List.of();
        externalCalendar = externalCalendar == null ? ExternalCalendarLink.none() : externalCalendar;
    }

    public static Schedule create(UUID userId, NewSchedule input) {
        return create(userId, input, ScheduleSource.MANUAL, null, ScheduleOrigin.none());
    }

    /**
     * 사용자가 AI 제안을 수락해 만든 일정. 원본 해석으로 되돌아갈 수 있게 {@code interpretationId}를
     * 남기고, 메신저에서 온 것이면 어느 대화의 어느 메시지였는지를 {@code origin}이 든다.
     *
     * <p>직접 넣은 입력에서 나온 일정에는 가리킬 메시지가 없어 {@code origin}이 비어 있다.
     */
    public static Schedule createFromInterpretation(
            UUID userId, NewSchedule input, UUID interpretationId, ScheduleOrigin origin) {
        return create(userId, input, ScheduleSource.AI, interpretationId, origin);
    }

    /**
     * 외부 캘린더에서 가져온 일정. 출처는 {@link ScheduleSource#IMPORTED}이고 {@code origin}이 어느
     * 캘린더의 어느 이벤트인지를 든다 — 메신저에서 온 일정이 어느 대화의 어느 메시지인지를 드는 것과
     * 같은 자리다. 서버만 채우는 값이라는 점도 같다.
     *
     * <p>{@code externalCalendar}는 비워 둔다. 그 칸은 이 일정을 <b>기기 캘린더로 내보낸</b> 짝이 쓴다.
     * 가져온 원본을 거기 적으면 애플 캘린더 동기화가 이 일정을 내보내고도 짝을 적을 자리가 없다.
     */
    public static Schedule imported(UUID userId, ImportedScheduleContent content, ScheduleOrigin origin) {
        return create(
                userId,
                new NewSchedule(
                        content.title(),
                        content.description(),
                        content.startAt(),
                        content.endAt(),
                        content.allDay(),
                        content.timezone(),
                        content.location(),
                        null,
                        List.of()),
                ScheduleSource.IMPORTED,
                null,
                origin);
    }

    /** 사용자 경로로 고칠 수 없는 일정인가. 원본을 외부 캘린더가 가진 일정이 그렇다. */
    public boolean isReadOnly() {
        return source == ScheduleSource.IMPORTED;
    }

    /** 회차를 날마다 짚어 볼 폭의 상한. 이보다 긴 기간이면 계열이 살아 있는 한 회차가 있다고 본다. */
    private static final int MAX_SCANNED_DAYS = 400;

    /**
     * {@code [from, to)}와 겹치는 회차가 하나라도 있는가. 반복하지 않는 일정은 자기 자신이 유일한 회차다.
     *
     * <p><b>규칙은 앱이 달력을 그리는 것과 같다</b>(omnime-ios {@code CalendarEvent.occurs}). 서버는 회차를 펼치지
     * 않고 계열 행을 그대로 내려보내므로, 여기서 다르게 세면 달력에 보이는 회차와 대상 찾기가 보는 회차가
     * 어긋난다. 날은 <b>일정 자신의 시간대</b>에서 센다 — 매주 월요일 회의는 그 일정이 잡힌 곳의 월요일이다.
     *
     * <ul>
     *   <li>매일 — 날마다. 매주 — 고른 요일마다, 고르지 않았으면 시작일의 요일마다.
     *   <li>매월 — 시작일의 날짜. 그 달에 없는 날(31일)은 그 달의 마지막 날이다. 매년 — 시작일의 월·일.
     *   <li>반복 종료일이 지난 날에는 회차가 없다. 처음 있었던 해를 적은 기념일은 그 해부터 돈다.
     * </ul>
     *
     * <p>겹침은 기간 조회와 같은 규칙이다 — 회차가 {@code to}보다 먼저 시작하고, {@code from} 이후에 시작하거나
     * {@code from}보다 늦게 끝나면 겹친다.
     */
    public boolean occursWithin(OffsetDateTime from, OffsetDateTime to) {
        if (from == null || to == null || !to.isAfter(from) || startAt == null) {
            return true;
        }
        if (recurrence != ScheduleRecurrence.NONE
                && scanStart(from).plusDays(MAX_SCANNED_DAYS).isBefore(dayOf(to))) {
            return true;
        }
        return firstOccurrenceWithin(from, to).isPresent();
    }

    /**
     * {@code [from, to)}와 겹치는 <b>첫 회차의 시작</b>. {@code to}가 비었으면 끝이 열린 기간이다 — "지금 이후 다음 회차"를
     * 찾을 때 쓴다. 규칙은 {@link #occursWithin}과 같다. 반복하지 않는 일정은 겹치면 자기 시작이다.
     *
     * <p>회차를 날마다 짚으므로 {@code from}부터 {@value #MAX_SCANNED_DAYS}일까지만 본다 — 해마다 도는 계열도 그 안에
     * 한 번은 온다. 그 안에 없으면(계열이 끝났거나 아직 시작하지 않았다) 비어 있다.
     */
    public Optional<OffsetDateTime> firstOccurrenceWithin(OffsetDateTime from, OffsetDateTime to) {
        if (from == null || startAt == null || (to != null && !to.isAfter(from))) {
            return Optional.empty();
        }
        Duration length = lengthOfOccurrence();
        if (recurrence == ScheduleRecurrence.NONE) {
            return overlaps(startAt, length, from, to) ? Optional.of(startAt) : Optional.empty();
        }
        ZonedDateTime first = startAt.atZoneSameInstant(timezone);
        LocalDate firstDay = first.toLocalDate();
        // 회차가 여러 날에 걸치면 기간보다 앞서 시작한 회차도 기간에 걸친다.
        LocalDate scanFrom = scanStart(from);
        LocalDate scanTo = scanFrom.plusDays(MAX_SCANNED_DAYS);
        if (to != null && dayOf(to).isBefore(scanTo)) {
            scanTo = dayOf(to);
        }
        LocalDate lastDay = recurrenceEndAt == null
                ? null
                : recurrenceEndAt.atZoneSameInstant(timezone).toLocalDate();
        LocalDate earliest = earliestOccurrenceDay(firstDay);
        for (LocalDate day = scanFrom; !day.isAfter(scanTo); day = day.plusDays(1)) {
            if (day.isBefore(earliest) || (lastDay != null && day.isAfter(lastDay))) {
                continue;
            }
            OffsetDateTime occurrence =
                    day.atTime(first.toLocalTime()).atZone(timezone).toOffsetDateTime();
            if (startsOccurrenceOn(day, firstDay) && overlaps(occurrence, length, from, to)) {
                return Optional.of(occurrence);
            }
        }
        return Optional.empty();
    }

    /** 회차 하나의 길이. 끝이 없거나 시작보다 앞서면 0이다. */
    public Duration lengthOfOccurrence() {
        return endAt == null || startAt == null || endAt.isBefore(startAt)
                ? Duration.ZERO
                : Duration.between(startAt, endAt);
    }

    private LocalDate scanStart(OffsetDateTime from) {
        return dayOf(from).minusDays(lengthOfOccurrence().toDays() + 1);
    }

    private LocalDate dayOf(OffsetDateTime moment) {
        return moment.atZoneSameInstant(timezone).toLocalDate();
    }

    /** {@code to}가 비었으면 끝이 열린 기간이다. */
    private static boolean overlaps(OffsetDateTime start, Duration length, OffsetDateTime from, OffsetDateTime to) {
        return (to == null || start.isBefore(to))
                && (!start.isBefore(from) || start.plus(length).isAfter(from));
    }

    /** 처음 있었던 해를 적은 기념일은 그 해부터, 나머지는 시작일부터. */
    private LocalDate earliestOccurrenceDay(LocalDate firstDay) {
        if (recurrence != ScheduleRecurrence.YEARLY
                || anniversarySinceYear == null
                || anniversarySinceYear >= firstDay.getYear()) {
            return firstDay;
        }
        return YearMonth.of(anniversarySinceYear, firstDay.getMonth())
                .atDay(Math.min(
                        firstDay.getDayOfMonth(),
                        YearMonth.of(anniversarySinceYear, firstDay.getMonth()).lengthOfMonth()));
    }

    private boolean startsOccurrenceOn(LocalDate day, LocalDate firstDay) {
        int clampedDay = Math.min(firstDay.getDayOfMonth(), day.lengthOfMonth());
        return switch (recurrence) {
            case NONE -> day.equals(firstDay);
            case DAILY -> true;
            case WEEKLY -> recurrenceWeekdays.isEmpty()
                    ? ChronoUnit.DAYS.between(firstDay, day) % 7 == 0
                    : recurrenceWeekdays.contains(day.getDayOfWeek().getValue());
            case MONTHLY -> day.getDayOfMonth() == clampedDay;
            case YEARLY -> day.getMonth() == firstDay.getMonth() && day.getDayOfMonth() == clampedDay;
        };
    }

    /**
     * 원본이 바뀐 것을 따라간다. 원본이 가진 칸만 바꾸고 나머지(외부 캘린더 짝 등)는 그대로 둔다.
     * 사용자 수정이 아니므로 {@link #applying}의 읽기 전용 검사를 지나지 않는다.
     */
    public Schedule reimportedWith(ImportedScheduleContent content) {
        ZoneId zoneId = parseTimezone(content.timezone());
        validateTimeRange(content.allDay(), content.startAt(), content.endAt());
        return new Schedule(
                id,
                userId,
                content.title(),
                content.description(),
                content.startAt(),
                content.endAt(),
                content.allDay(),
                zoneId,
                content.location(),
                color,
                categoryId,
                source,
                interpretationId,
                origin,
                externalCalendar,
                status,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays);
    }

    private static Schedule create(
            UUID userId, NewSchedule input, ScheduleSource source, UUID interpretationId, ScheduleOrigin origin) {
        ZoneId zoneId = parseTimezone(input.timezone());
        validateTimeRange(input.allDay(), input.startAt(), input.endAt());
        validateRecurrenceEndAt(input.recurrence(), input.startAt(), input.recurrenceEndAt());
        return new Schedule(
                UuidV7.generate(),
                userId,
                input.title(),
                input.description(),
                input.startAt(),
                input.endAt(),
                input.allDay(),
                zoneId,
                input.location(),
                input.color(),
                input.categoryId(),
                source,
                interpretationId,
                origin == null ? ScheduleOrigin.none() : origin,
                input.externalCalendar(),
                ScheduleStatus.ACTIVE,
                input.reminderMinutesBeforeList(),
                input.recurrence(),
                input.recurrenceEndAt(),
                input.recurrenceWeekdays(),
                input.anniversarySinceYear(),
                input.milestoneDays());
    }

    /**
     * 준 필드만 바꾼 새 일정을 만든다. {@code source}/{@code interpretationId}/{@code origin}/
     * {@code status}는 이 CRUD 범위 밖이라 바뀌지 않는다.
     *
     * <p>사용자의 수정이 지나는 자리라, 읽기 전용 일정이면 {@link ReadOnlyScheduleException}을 던진다.
     *
     * <p>{@code categoryId}는 예외다. {@code null}을 "그대로 두기"로 해석하면 무카테고리로 되돌릴
     * 방법이 없으므로, {@link ScheduleUpdate#clearCategory()}로 명시적으로 비운다.
     */
    public Schedule applying(ScheduleUpdate update) {
        // 읽기 전용 일정에 들어오는 사용자 수정은 전부 막는다 — 앱의 편집도, 수락한 AI 변경 제안도
        // 이 자리를 지난다. 외부 캘린더 짝만 바꾸는 수정은 내용이 아니라서 받는다.
        if (isReadOnly() && !update.touchesOnlyExternalCalendar()) {
            throw new ReadOnlyScheduleException(id);
        }
        String newTitle = update.title() != null ? update.title() : title;
        String newDescription = update.description() != null ? update.description() : description;
        OffsetDateTime newStartAt = update.startAt() != null ? update.startAt() : startAt;
        OffsetDateTime newEndAt = update.endAt() != null ? update.endAt() : endAt;
        boolean newAllDay = update.allDay() != null ? update.allDay() : allDay;
        ZoneId newTimezone = update.timezone() != null ? parseTimezone(update.timezone()) : timezone;
        String newLocation = update.location() != null ? update.location() : location;
        String newColor = update.color() != null ? update.color() : color;
        UUID newCategoryId = resolveCategoryId(update);
        List<Integer> newReminders = update.reminderMinutesBeforeList() != null
                ? update.reminderMinutesBeforeList()
                : reminderMinutesBeforeList;
        ScheduleRecurrence newRecurrence = update.recurrence() != null ? update.recurrence() : recurrence;
        OffsetDateTime newRecurrenceEndAt = resolveRecurrenceEndAt(update);
        ExternalCalendarLink newExternalCalendar = resolveExternalCalendar(update);

        validateTimeRange(newAllDay, newStartAt, newEndAt);
        validateRecurrenceEndAt(newRecurrence, newStartAt, newRecurrenceEndAt);

        return new Schedule(
                id,
                userId,
                newTitle,
                newDescription,
                newStartAt,
                newEndAt,
                newAllDay,
                newTimezone,
                newLocation,
                newColor,
                newCategoryId,
                source,
                interpretationId,
                origin,
                newExternalCalendar,
                status,
                newReminders,
                newRecurrence,
                newRecurrenceEndAt,
                update.recurrenceWeekdays() != null ? update.recurrenceWeekdays() : recurrenceWeekdays,
                update.anniversarySinceYear() != null ? update.anniversarySinceYear() : anniversarySinceYear,
                update.milestoneDays() != null ? update.milestoneDays() : milestoneDays);
    }

    /**
     * 외부 캘린더와의 짝도 {@code categoryId}와 같은 이유로 비우는 수단을 따로 둔다. 동기화를 끄거나
     * 외부에서 그 이벤트가 사라지면 짝이 없어져야 하는데, {@code null}이 "그대로 두기"이면 한 번 걸린
     * 짝을 영영 떼지 못한다.
     *
     * <p><b>빈 짝은 "그대로 두기"다.</b> 컨트롤러는 본문에 짝이 없어도 {@link ExternalCalendarLink}를 만들어
     * 넘기고, 그 값은 {@code null}이 아니라 비어 있는 짝이다. 그것을 새 값으로 받으면 짝을 모르는 수정(앱의
     * 편집 폼)이 올 때마다 짝이 지워져, 동기화가 이 일정을 알아보지 못하고 같은 이벤트를 한 벌 더 들인다.
     */
    private ExternalCalendarLink resolveExternalCalendar(ScheduleUpdate update) {
        if (update.clearExternalCalendar()) {
            return ExternalCalendarLink.none();
        }
        ExternalCalendarLink given = update.externalCalendar();
        return given != null && given.isPresent() ? given : externalCalendar;
    }

    /** {@code categoryId}와 같은 이유로 비우는 수단을 따로 둔다 — {@link ScheduleUpdate}에 적어 뒀다. */
    private OffsetDateTime resolveRecurrenceEndAt(ScheduleUpdate update) {
        if (update.clearRecurrenceEndAt()) {
            return null;
        }
        return update.recurrenceEndAt() != null ? update.recurrenceEndAt() : recurrenceEndAt;
    }

    private UUID resolveCategoryId(ScheduleUpdate update) {
        if (update.clearCategory()) {
            return null;
        }
        return update.categoryId() != null ? update.categoryId() : categoryId;
    }

    /**
     * <b>종일 깃발은 끝을 <i>생략할 수 있게</i> 할 뿐 순서 검사를 끄지 않는다.</b> 끄면 깃발 하나로
     * 끝이 시작보다 앞선 일정이 저장되고, 겹침으로 판정하는 기간 조회가 그 일정을 영영 찾지 못한다 —
     * 사용자에게는 "저장은 됐는데 달력에 없는 일정"으로 보인다.
     */
    private static void validateTimeRange(boolean allDay, OffsetDateTime startAt, OffsetDateTime endAt) {
        if (endAt == null) {
            // 종일 일정은 끝을 적지 않아도 그날 하루로 읽힌다.
            if (allDay) {
                return;
            }
            throw new ScheduleEndAtRequiredException();
        }
        // 길이가 0인 일정(endAt == startAt)은 유효하다. 시각 하나를 찍어 두는 쓰임이 있다.
        if (endAt.isBefore(startAt)) {
            throw new InvalidScheduleTimeRangeException();
        }
    }

    /** 반복하지 않는 일정의 종료 시각은 어차피 버려지므로 순서를 따지지 않는다. */
    private static void validateRecurrenceEndAt(
            ScheduleRecurrence recurrence, OffsetDateTime startAt, OffsetDateTime recurrenceEndAt) {
        if (recurrence == null || recurrence == ScheduleRecurrence.NONE) {
            return;
        }
        if (recurrenceEndAt != null && recurrenceEndAt.isBefore(startAt)) {
            throw new InvalidRecurrenceEndAtException();
        }
    }

    private static String validatedTitle(String title) {
        if (title == null || title.isBlank()) {
            throw new InvalidScheduleTitleException("must not be blank");
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            throw new InvalidScheduleTitleException("must not exceed " + MAX_TITLE_LENGTH + " characters");
        }
        return title;
    }

    private static ZoneId parseTimezone(String timezone) {
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException e) {
            throw new InvalidTimezoneException(timezone, e);
        }
    }

    /**
     * 중복 오프셋은 제거하고, 범위를 벗어난 오프셋은 거부한다.
     *
     * <p><b>음수는 시작 뒤를 가리킨다</b>({@link #MAX_REMINDER_MINUTES_AFTER}). 하루 종일 일정이
     * 그날 몇 시에 알릴지를 이 부호로 담는다.
     */
    private static List<Integer> normalizeReminders(List<Integer> reminderMinutesBeforeList) {
        for (Integer minutesBefore : reminderMinutesBeforeList) {
            if (minutesBefore == null
                    || minutesBefore < -MAX_REMINDER_MINUTES_AFTER
                    || minutesBefore > MAX_REMINDER_MINUTES_BEFORE) {
                throw new InvalidReminderOffsetException(minutesBefore);
            }
        }
        return reminderMinutesBeforeList.stream().distinct().toList();
    }
}
