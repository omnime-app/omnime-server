package com.jaeychoi.omnime.domain.schedule.model;

import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Objects;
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
import com.jaeychoi.omnime.domain.schedule.lunar.LunarEdit;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 확정된 일정. AI가 해석한 제안({@code ScheduleDraft})과는 별도 타입이다.
 *
 * <p>id는 UUIDv7이다. 값 자체가 생성 시각순으로 정렬되어 인덱스 삽입이 한쪽 끝에 모인다. 다만 그
 * 순서는 <b>생성 시각</b>이지 일정 시각이 아니므로, 목록 정렬에는 여전히 {@code startAt}을 쓴다.
 *
 * <p>{@code recurrence}는 규칙만 담는다. 개별 회차로 펼치는 일은 클라이언트가 하고, 서버는 계열을
 * 한 행으로 유지한다. {@code recurrenceEndAt}이 {@code null}이면 끝나지 않는 계열이다.
 *
 * <p><b>근무인가</b>({@link #isShift})는 하나다 — 저장소의 근무 곁 줄({@code schedule_shifts})이 있으면 개인 근무({@code personalShift})나
 * 근무표 근무({@code rosterId})로 실린다(재설계 PR-C 4-2).
 *
 * <p>{@code rosterId}가 있으면 근무표가 만든 근무다(게시본 칸 {@code roster_cells.schedule_id}가 이 일정을 가리킨다, 빠진 칸 포함). <b>근무표
 * 근무는 근무표에서만 바뀐다</b> — 사람(앱)·AI가 지나는 모든 쓰기는 {@link #requireUserWritable}·{@link #applying}에서 막히고 자기 알림·외부
 * 캘린더 짝만 받는다. 근무표는 {@link #asShiftMovedTo}로만 고친다.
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
        boolean readOnly,
        UUID interpretationId,
        ScheduleOrigin origin,
        ExternalCalendarLink externalCalendar,
        List<Integer> reminderMinutesBeforeList,
        ScheduleRecurrence recurrence,
        OffsetDateTime recurrenceEndAt,
        List<Integer> recurrenceWeekdays,
        Integer anniversarySinceYear,
        List<Integer> milestoneDays,
        UUID rosterId,
        PersonalShift personalShift,
        ScheduleLunar lunar) {

    /** 음력이 아닌 일정 — 음력 곁 줄이 생기기 전의 모든 길이 이 모양으로 만든다. */
    public Schedule(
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
            boolean readOnly,
            UUID interpretationId,
            ScheduleOrigin origin,
            ExternalCalendarLink externalCalendar,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            UUID rosterId,
            PersonalShift personalShift) {
        this(
                id,
                userId,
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
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                rosterId,
                personalShift,
                null);
    }

    /** 개인 근무가 아닌 일정 — 개인 근무 칸이 생기기 전의 모든 길이 이 모양으로 만든다. */
    public Schedule(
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
            boolean readOnly,
            UUID interpretationId,
            ScheduleOrigin origin,
            ExternalCalendarLink externalCalendar,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays,
            UUID rosterId) {
        this(
                id,
                userId,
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
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                rosterId,
                (PersonalShift) null);
    }

    /** 근무가 아닌 일정 — 근무표 칸이 생기기 전의 모든 길이 이 모양으로 만든다. */
    public Schedule(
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
            boolean readOnly,
            UUID interpretationId,
            ScheduleOrigin origin,
            ExternalCalendarLink externalCalendar,
            List<Integer> reminderMinutesBeforeList,
            ScheduleRecurrence recurrence,
            OffsetDateTime recurrenceEndAt,
            List<Integer> recurrenceWeekdays,
            Integer anniversarySinceYear,
            List<Integer> milestoneDays) {
        this(
                id,
                userId,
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
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                (UUID) null);
    }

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
        // 근무 날은 시작 시각을 일정의 시간대로 읽은 날짜다 — 시각을 옮기면 저절로 다시 센다(앱이 보내지 않는다).
        if (personalShift != null && startAt != null && timezone != null) {
            personalShift = personalShift.on(startAt.atZoneSameInstant(timezone).toLocalDate());
        }
    }

    /**
     * 사용자 경로(앱)로 만든 일정. <b>짝을 싣고 만들어지면 외부 캘린더에서 가져온 사본으로 적는다</b>
     * ({@link ExternalCalendarLink#imported()}) — 출처도 {@link ScheduleSource#CALENDAR}다. 캘린더 동기화는 외부 원본을 가져올
     * 때만 만들기 요청에 짝을 싣고, 우리 일정을 내보낸 짝은 나중에 수정으로 붙인다 — 그래서 "만들 때 짝이 있었다"가 곧
     * "가져왔다"다. 아이폰 캘린더는 양쪽으로 맞추므로 가져온 일정도 고칠 수 있다(읽기 전용이 아니다).
     */
    public static Schedule create(UUID userId, NewSchedule input) {
        ExternalCalendarLink pair = input.externalCalendar().withImported(true);
        return create(
                userId,
                input,
                pair.isPresent() ? ScheduleSource.CALENDAR : ScheduleSource.MANUAL,
                false,
                null,
                ScheduleOrigin.none(),
                pair);
    }

    /**
     * 사용자가 AI 제안을 수락해 만든 일정. 원본 해석으로 되돌아갈 수 있게 {@code interpretationId}를
     * 남기고, 메신저에서 온 것이면 어느 대화의 어느 메시지였는지를 {@code origin}이 든다.
     *
     * <p>직접 넣은 입력에서 나온 일정에는 가리킬 메시지가 없어 {@code origin}이 비어 있다.
     */
    public static Schedule createFromInterpretation(
            UUID userId, NewSchedule input, UUID interpretationId, ScheduleOrigin origin) {
        return create(userId, input, ScheduleSource.AI, false, interpretationId, origin, input.externalCalendar());
    }

    /**
     * 서버가 바깥 캘린더(네이버 예약 등)에서 한 방향으로 가져온 일정. 출처는 {@link ScheduleSource#CALENDAR}이고 <b>읽기 전용</b>이다
     * — 원본이 바뀌면 따라 바뀌고 원본이 사라지면 함께 사라진다. {@code origin}이 어느 캘린더의 어느 이벤트인지를 든다(제공자 키·캘린더
     * 주소·캘린더 이름·이벤트 id). 저장소는 이것을 일정의 출처 칸이 아니라 캘린더 이음({@code calendar_event_links})에 적고 거기서
     * 다시 읽는다 — 출처 칸(source_*)은 메신저 전용이다.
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
                ScheduleSource.CALENDAR,
                true,
                null,
                origin,
                ExternalCalendarLink.none());
    }

    /**
     * 사용자 경로로 고칠 수 없는 일정인가. 한 방향으로만 가져오는 연결(네이버 예약)에서 온 일정이 그렇다 — 가져올 때 정해져
     * 출처 곁 줄({@code schedule_origins.kind = CALENDAR_SERVER})에 적히고 바뀌지 않는다. 거르는 곳(AI 대상 찾기 등)은 이 값이나 그 칸만 본다. 출처가
     * {@link ScheduleSource#CALENDAR}여도 아이폰에서 가져온 일정은 고칠 수 있다.
     */
    public boolean isReadOnly() {
        return readOnly;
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
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                rosterId,
                personalShift,
                lunar);
    }

    private static Schedule create(
            UUID userId,
            NewSchedule input,
            ScheduleSource source,
            boolean readOnly,
            UUID interpretationId,
            ScheduleOrigin origin,
            ExternalCalendarLink externalCalendar) {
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
                readOnly,
                interpretationId,
                origin == null ? ScheduleOrigin.none() : origin,
                externalCalendar,
                input.reminderMinutesBeforeList(),
                input.recurrence(),
                input.recurrenceEndAt(),
                input.recurrenceWeekdays(),
                input.anniversarySinceYear(),
                input.milestoneDays(),
                null,
                null,
                input.lunar() == null
                        ? null
                        : input.lunar().requireStartOn(localDate(input.startAt(), zoneId), input.recurrence()));
    }

    /**
     * 준 필드만 바꾼 새 일정을 만든다. {@code source}/{@code interpretationId}/{@code origin}은
     * 만들 때의 사실이라(출처, 재설계 PR-E) 이 CRUD 범위 밖이고 바뀌지 않는다.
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

        // 근무면 내용은 그대로여야 한다 — 앱은 고치지 않은 칸도 다시 보내므로 바뀐 결과로 견준다. 자기 알림·외부 캘린더 짝만 받는다.
        Schedule after = new Schedule(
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
                readOnly,
                interpretationId,
                origin,
                newExternalCalendar,
                newReminders,
                newRecurrence,
                newRecurrenceEndAt,
                update.recurrenceWeekdays() != null ? update.recurrenceWeekdays() : recurrenceWeekdays,
                update.anniversarySinceYear() != null ? update.anniversarySinceYear() : anniversarySinceYear,
                update.milestoneDays() != null ? update.milestoneDays() : milestoneDays,
                rosterId,
                personalShift,
                resolveLunar(update.lunar(), newStartAt, newTimezone, newRecurrence));
        if (isRosterShift() && !after.sameContentAs(this)) {
            throw new ReadOnlyScheduleException(id);
        }
        return after;
    }

    /**
     * 개인 근무로 — 근무 시간대에서 복사한 값과 그 시간대가 정한 시각을 함께 얹는다. 여러 날 만들기와 시간대 바꾸기(PATCH
     * {@code shiftTypeId})가 부른다. 근무 날은 새 시작 시각으로 다시 센다.
     */
    public Schedule withPersonalShift(PersonalShift shift, OffsetDateTime newStartAt, OffsetDateTime newEndAt) {
        validateTimeRange(false, newStartAt, newEndAt);
        return new Schedule(
                id,
                userId,
                title,
                description,
                newStartAt,
                newEndAt,
                false,
                timezone,
                location,
                color,
                categoryId,
                source,
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                rosterId,
                shift,
                lunar);
    }

    /**
     * 저장소가 적은 개인 근무로 바꾼다 — 근무 종류 밖으로 옮겨 근무 줄을 지웠으면 비어 있다(설계 7절). 값·근무 날은 저장소가 적은 그대로다.
     */
    public Schedule withPersonalShiftAsStored(PersonalShift stored) {
        if (java.util.Objects.equals(stored, personalShift)) {
            return this;
        }
        return new Schedule(
                id,
                userId,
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
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                rosterId,
                stored,
                lunar);
    }

    /**
     * 저장소가 적은 기념일 값으로 — 성격이 기념일이 아닌 것으로 정해진 일정에는 기념일 곁 줄을 두지 않는다(재설계 PR-E 7절 ScheduleShape). 같으면 그대로다.
     */
    public Schedule withAnniversaryAsStored(Integer storedSinceYear, List<Integer> storedMilestoneDays) {
        List<Integer> days = storedMilestoneDays == null ? List.of() : storedMilestoneDays;
        if (Objects.equals(storedSinceYear, anniversarySinceYear) && days.equals(milestoneDays)) {
            return this;
        }
        return new Schedule(
                id,
                userId,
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
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                storedSinceYear,
                days,
                rosterId,
                personalShift,
                lunar);
    }

    /** 근무인가 — 개인 근무든 근무표 근무든(저장소의 근무 곁 줄이 있다). 연장·근무 종료 알림·근무 합계가 이것으로 가른다. */
    public boolean isShift() {
        return personalShift != null || rosterId != null;
    }

    /** 근무표가 만든 근무인가(게시본 칸이 가리킨다) — 앱·AI의 길로는 보기와 자기 알림만이다. */
    public boolean isRosterShift() {
        return rosterId != null;
    }

    /**
     * 사람·AI의 쓰기(내용 고치기·지우기·체크·하위 작업)가 지나는 문. 근무면 막는다 — 근무는 근무표에서만 바뀐다. 자기 알림·외부 캘린더 짝은
     * {@link #applying}이 따로 받는다.
     *
     * @throws ReadOnlyScheduleException 근무다
     */
    public Schedule requireUserWritable() {
        if (isRosterShift()) {
            throw new ReadOnlyScheduleException(id);
        }
        return this;
    }

    /** 이 일정을 그 근무표의 근무로 — 근무를 만들 때 한 번. */
    public Schedule asShiftOf(UUID roster) {
        return new Schedule(
                id,
                userId,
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
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                roster,
                personalShift,
                lunar);
    }

    /**
     * 근무표가 근무를 근무표 값으로 맞춘다 — 근무표만 부르는 길이라 {@link #applying}의 막기를 지나지 않는다.
     *
     * @param newReminders 근무표의 미리 알림. {@code null}이면 지금 알림(멤버가 바꾼 것일 수 있다)을 그대로 둔다
     */
    public Schedule asShiftMovedTo(
            String newTitle,
            OffsetDateTime newStartAt,
            OffsetDateTime newEndAt,
            ZoneId zone,
            String newLocation,
            String newDescription,
            List<Integer> newReminders) {
        if (!isRosterShift()) {
            throw new IllegalStateException("only a shift is moved by its roster");
        }
        validateTimeRange(false, newStartAt, newEndAt);
        return new Schedule(
                id,
                userId,
                newTitle,
                newDescription,
                newStartAt,
                newEndAt,
                false,
                zone,
                newLocation,
                color,
                categoryId,
                source,
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                newReminders == null ? reminderMinutesBeforeList : newReminders,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                rosterId,
                personalShift,
                lunar);
    }

    /** 사람이 보는 내용이 같은가 — 자기 알림과 외부 캘린더 짝은 내용이 아니다. */
    private boolean sameContentAs(Schedule other) {
        return Objects.equals(title, other.title)
                && Objects.equals(description, other.description)
                && Objects.equals(
                        startAt == null ? null : startAt.toInstant(),
                        other.startAt == null ? null : other.startAt.toInstant())
                && Objects.equals(
                        endAt == null ? null : endAt.toInstant(), other.endAt == null ? null : other.endAt.toInstant())
                && allDay == other.allDay
                && Objects.equals(timezone, other.timezone)
                && Objects.equals(location, other.location)
                && Objects.equals(color, other.color)
                && Objects.equals(categoryId, other.categoryId)
                && recurrence == other.recurrence
                && Objects.equals(recurrenceEndAt, other.recurrenceEndAt)
                && Objects.equals(recurrenceWeekdays, other.recurrenceWeekdays)
                && Objects.equals(anniversarySinceYear, other.anniversarySinceYear)
                && Objects.equals(milestoneDays, other.milestoneDays)
                && Objects.equals(lunar, other.lunar);
    }

    /** 사용자가 음력으로 고른 일정인가 — 음력 곁 줄이 있다. */
    public boolean isLunar() {
        return lunar != null;
    }

    /** 음력 날만 바꾼 같은 일정 — 계열을 쪼갠 새 계열이 옛 계열의 음력을 물려받을 때. 시작 날과 맞는지는 부르는 쪽이 정한다. */
    public Schedule withLunar(ScheduleLunar newLunar) {
        if (Objects.equals(newLunar, lunar)) {
            return this;
        }
        return new Schedule(
                id,
                userId,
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
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                recurrence,
                recurrenceEndAt,
                recurrenceWeekdays,
                anniversarySinceYear,
                milestoneDays,
                rosterId,
                personalShift,
                newLunar);
    }

    /**
     * 수정 뒤의 음력 날. 새 값은 새 시작 날(새 시간대)이 그 반복의 회차 자리여야 하고({@link ScheduleLunar#requireStartOn}, 서버는 앱을 믿지
     * 않는다), 지우면 양력이다. <b>그대로 두는 수정이
     * 시작 날을 옮기면 새 날의 음력 날을 따른다</b> — AI 변경·종류 바꾸기처럼 음력을 모르는 길이 음력 일정을 옮겨도 음력으로 남고 엔진이 새 날로
     * 돈다. 새 날이 지금 음력 날의 회차 자리면(옮겨 맞춘 해·30일 없는 달) 그대로 둔다.
     */
    private ScheduleLunar resolveLunar(
            LunarEdit edit, OffsetDateTime newStartAt, ZoneId newTimezone, ScheduleRecurrence newRecurrence) {
        LocalDate day = localDate(newStartAt, newTimezone);
        if (edit == null || edit.keeps()) {
            if (lunar == null || lunar.landsOn(day, newRecurrence)) {
                return lunar;
            }
            return ScheduleLunar.on(lunar.calendar(), day);
        }
        return edit.clear() ? null : edit.value().requireStartOn(day, newRecurrence);
    }

    /** 새 시작 날에도 맞으면 그 음력 날, 아니면 음력을 뗀다(일정 모양을 맞추는 길이라 거절하지 않는다). */
    private ScheduleLunar lunarStillOn(LocalDate day, ScheduleRecurrence newRecurrence) {
        return lunar != null && lunar.landsOn(day, newRecurrence) ? lunar : null;
    }

    /** 시작 시각의 일정 시간대 날짜 — 음력 날은 일정 시간대에서 센다. */
    private static LocalDate localDate(OffsetDateTime moment, ZoneId zone) {
        return moment.atZoneSameInstant(zone).toLocalDate();
    }

    /**
     * 요일 목록을 {@code days}일 옮긴 모양(1=월..7=일, 차례대로). 매주 계열을 날짜째 옮기면 요일도 함께 간다 — "매주 월·수 회의 이틀
     * 뒤로"는 수·금이다(2026-09-29 결정 9). 요일을 적지 않은 계열(시작 요일이 곧 반복 요일)은 빈 목록 그대로다.
     */
    public List<Integer> weekdaysShiftedBy(long days) {
        int shift = (int) Math.floorMod(days, 7L);
        return recurrenceWeekdays.stream()
                .map(day -> (day - 1 + shift) % 7 + 1)
                .sorted()
                .toList();
    }

    /**
     * 여정의 모양으로 접는다 — <b>하루 종일, 반복 없음</b>(2026-09-27 결정). 여정은 날짜로만 잡고 시각은
     * 안에 든 코스가 가진다.
     *
     * <p>날은 {@link ItineraryDays}로 자르고, 시작 날 0시부터 마지막 날 다음 날 0시까지로 둔다 — 앱이 하루 종일 일정을
     * 보내는 모양과 같다.
     *
     * <p>거절하지 않고 접는 까닭은 여정 종류로 들어오는 길이 앱의 여정 폼만이 아니어서다. AI 제안을 받아들이면
     * 해석한 시각을 들고 오고, 종류의 성격을 여정으로 바꾸면 그 종류의 일정은 시각·반복을 가진 채다. 어느 길로
     * 왔든 저장되는 값이 같은 규칙을 지키도록 한 자리에서 맞춘다.
     *
     * <p>반복을 끄면 반복에 딸린 칸(끝나는 날·요일·기념일의 해와 회차)도 뜻을 잃어 함께 비운다.
     */
    public Schedule asItinerary() {
        ItineraryDays days = ItineraryDays.of(this);
        return new Schedule(
                id,
                userId,
                title,
                description,
                days.first().atStartOfDay(timezone).toOffsetDateTime(),
                days.last().plusDays(1).atStartOfDay(timezone).toOffsetDateTime(),
                true,
                timezone,
                location,
                color,
                categoryId,
                source,
                readOnly,
                interpretationId,
                origin,
                externalCalendar,
                reminderMinutesBeforeList,
                ScheduleRecurrence.NONE,
                null,
                List.of(),
                null,
                List.of(),
                rosterId,
                personalShift,
                lunarStillOn(days.first(), ScheduleRecurrence.NONE));
    }

    /**
     * 외부 캘린더와의 짝도 {@code categoryId}와 같은 이유로 비우는 수단을 따로 둔다. 동기화를 끄거나
     * 외부에서 그 이벤트가 사라지면 짝이 없어져야 하는데, {@code null}이 "그대로 두기"이면 한 번 걸린
     * 짝을 영영 떼지 못한다.
     *
     * <p><b>빈 짝은 "그대로 두기"다.</b> 컨트롤러는 본문에 짝이 없어도 {@link ExternalCalendarLink}를 만들어
     * 넘기고, 그 값은 {@code null}이 아니라 비어 있는 짝이다. 그것을 새 값으로 받으면 짝을 모르는 수정(앱의
     * 편집 폼)이 올 때마다 짝이 지워져, 동기화가 이 일정을 알아보지 못하고 같은 이벤트를 한 벌 더 들인다.
     *
     * <p><b>수정은 짝의 방향({@link ExternalCalendarLink#imported()})을 바꾸지 않는다.</b> 짝이 없던 일정에 수정으로
     * 붙는 짝은 내보낸 짝이라 거짓 그대로이고, 가져온 사본의 애플 id가 바뀌어 다시 붙어도 가져온 사본 그대로다. 방향이
     * 풀리는 것은 짝을 비울 때뿐이다.
     */
    private ExternalCalendarLink resolveExternalCalendar(ScheduleUpdate update) {
        if (update.clearExternalCalendar()) {
            return ExternalCalendarLink.none();
        }
        ExternalCalendarLink given = update.externalCalendar();
        return given != null && given.isPresent() ? given.withImported(externalCalendar.imported()) : externalCalendar;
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
    public static List<Integer> normalizeReminders(List<Integer> reminderMinutesBeforeList) {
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
