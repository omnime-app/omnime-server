package com.jaeychoi.omnime.domain.schedule.occurrence;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTimeRangeException;
import com.jaeychoi.omnime.domain.schedule.exception.InvalidScheduleTitleException;
import com.jaeychoi.omnime.domain.schedule.exception.ReadOnlyScheduleException;
import com.jaeychoi.omnime.domain.schedule.exception.ScheduleEndAtRequiredException;
import com.jaeychoi.omnime.domain.schedule.lunar.ScheduleLunar;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 한 일정이 <b>보는 사람의 시간대에서</b> 어느 날 어느 회차로 도는지. 서버는 계열을 한 행으로 두고 회차로 펼치지
 * 않는데, "이번 주에 실제로 무엇이 있나"(대상 찾기, 기간 안 회차 목록)에는 회차가 필요하다.
 *
 * <p><b>규칙은 앱과 한 글자도 다르지 않아야 한다</b> — omnime-ios {@code CalendarEvent}의 {@code occurs(on:)},
 * {@code occurrenceStart(on:)}, {@code earliestDay}, {@code lastDay}, {@code daySpan}, {@code startsOccurrence}를 옮겼다.
 * 어긋나면 달력에 보이는 회차와 서버가 말하는 회차가 다르다. 날은 {@code zone}에서 센다 — 앱이 사용자 시간대의
 * 달력({@code Calendar.app})으로 세는 것과 같다. 회차 예외의 규칙도 앱과 같은 사례표(OVR-01~23,
 * {@code docs/fixtures/occurrence-overrides.json})로 고정한다.
 *
 * <p><b>원래 회차의 벽시계 시각도 {@code zone}에서 센다</b> — 첫 회차 시작을 {@code zone}으로 옮긴 벽시계 시각을 회차마다
 * 되풀이한다. 일정 자신의 시간대({@code Schedule.timezone})는 여기서 쓰지 않는다. 그래서 일정 시간대에만 서머타임이 있으면
 * 서머타임 뒤 회차는 그 시간대의 벽시계로 한 시간 어긋난다(사례 OVR-23). 앱의 달력이 같은 규칙이라 서버도 따른다.
 *
 * <ul>
 *   <li>일정이 차지하는 마지막 날은 끝의 날이다. 끝이 자정 정각이면 그 전날까지다. 끝이 없거나 시작보다 앞서면 첫날뿐이다.
 *   <li>매일 — 날마다. 매주 — 고른 요일마다(1=월..7=일), 고르지 않았으면 첫날에서 7일 간격.
 *   <li>매월 — 첫날의 날짜. 그 달에 없으면(31일) 그 달의 마지막 날. 매년 — 첫날의 월·일, 날짜는 같은 방식으로 맞춘다.
 *   <li>처음 해를 적은 매년 기념일은 그 해부터 돈다(등록한 해보다 앞설 때만).
 *   <li>반복 종료일보다 뒤인 날에는 없다. 여러 날에 걸친 회차는 회차마다 같은 날 수를 차지한다.
 *   <li>반복하지 않는 며칠째 기념일은 첫날에서 센 회차(100·200일…)마다 그날 하나씩 더 있다.
 * </ul>
 *
 * <p><b>회차 예외</b>({@link OccurrenceOverrides})는 반복 계열에만 뜻이 있다. 지운 회차는 없고, 옮긴 회차는 원래 자리에
 * 없고 새 시각에 있다(원래 날짜가 기간 밖이어도, 계열이 끝난 뒤여도). 이름·장소만 바꾼 회차는 제자리에 그 이름으로 있다.
 * 키 날짜가 지금 규칙의 회차가 아닌 예외(고아)는 없는 것으로 읽는다 — 계열 저장이 지우지만 한 번 더 막는다.
 *
 * <p><b>음력 계열</b>({@link Schedule#lunar()}이 있는 매월·매년)은 음력 달 자료로 돈다({@link ScheduleLunar}, 사례표
 * {@code api/fixtures/lunar-occurrence-cases.json}). 음력 날은 <b>일정 시간대</b>에서 센다 — 고른 음력 날이 일정 시간대의 날이라서다(보는
 * 사람 시간대로 세면 첫 회차부터 다른 음력 날이 된다). 회차의 시작은 그 양력 날에 첫 회차의 벽시계 시각(일정 시간대)이고 길이는 첫 회차와
 * 같다. 그 시작이 보는 사람 시간대의 어느 날인지가 회차의 키다. 자료 범위 밖의 해에는 회차가 없다. 매일·매주·반복 없음은 음력 곁 줄이
 * 있어도 양력 그대로다.
 */
public record ScheduleOccurrences(Schedule schedule, ZoneId zone, OccurrenceOverrides overrides) {

    /** 날을 짚어 볼 폭의 상한. 해마다 도는 계열도 이 안에 한 번은 온다. */
    private static final int MAX_SCANNED_DAYS = 400;

    /**
     * 음력 매년 계열의 폭. 윤달로 고른 계열은 윤달 없는 해(평달)에서 윤달 있는 해(13달, 윤달은 평달 한 달 뒤)로 넘어갈 때 회차 사이가
     * 384 + 30일까지 벌어진다.
     */
    private static final int MAX_SCANNED_DAYS_LUNAR = 430;

    /** 이 회차만의 이름이 담기는 칸의 폭. 일정 제목과 같다. */
    private static final int MAX_TITLE_LENGTH = 255;

    public ScheduleOccurrences {
        if (schedule == null || zone == null) {
            throw new IllegalArgumentException("occurrences need a schedule and the viewer's zone");
        }
        overrides = overrides == null || schedule.recurrence() == ScheduleRecurrence.NONE
                ? OccurrenceOverrides.none()
                : overrides;
    }

    public static ScheduleOccurrences of(Schedule schedule, ZoneId zone) {
        return new ScheduleOccurrences(schedule, zone, OccurrenceOverrides.none());
    }

    public static ScheduleOccurrences of(Schedule schedule, ZoneId zone, OccurrenceOverrides overrides) {
        return new ScheduleOccurrences(schedule, zone, overrides);
    }

    /**
     * 그 날에 이 일정이 걸려 있는가(회차가 그 날을 차지하는가). 앱의 {@code occurs(on:)}. 원래 회차가 그날을 덮고 그
     * 회차가 지워지거나 옮겨지지 않았거나, 옮긴 회차가 그날을 덮으면 참이다.
     */
    public boolean occursOn(LocalDate day) {
        if (schedule.startAt() == null) {
            return false;
        }
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            if (day.isBefore(earliestDay())) {
                return false;
            }
            if (!schedule.milestoneDays().isEmpty()) {
                long elapsed = ChronoUnit.DAYS.between(firstDay(), day);
                return !day.isAfter(lastDay()) || schedule.milestoneDays().contains((int) elapsed);
            }
            return !day.isAfter(lastDay());
        }
        return originalCovering(day).isPresent() || movedCovering(day).isPresent();
    }

    /**
     * 그 날이 속한 회차의 <b>원래 날짜</b>(키). 반복하지 않으면 일정 자체의 첫날이다. 앱의 {@code occurrenceStart(on:)}.
     * 옮긴 회차가 그날을 덮으면 그 회차의 원래 날짜다 — 완료·체크·편집이 이 날짜로 그 회차를 찾는다.
     */
    public Optional<LocalDate> occurrenceStartOn(LocalDate day) {
        if (!occursOn(day)) {
            return Optional.empty();
        }
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            return Optional.of(firstDay());
        }
        return originalCovering(day).or(() -> movedCovering(day));
    }

    /**
     * {@code [from, to)}와 겹치는 회차들, 시작 순(같은 순간이면 원래 날짜 순). 겹침은 기간 조회와 같은 규칙이다 — 회차가
     * {@code to}보다 먼저 시작하고, {@code from} 이후에 시작하거나 {@code from}보다 늦게 끝나면 겹친다. {@code to}가
     * 비었으면 끝이 열린 기간이다. 원래 회차는 {@code from}부터 최대 {@value #MAX_SCANNED_DAYS}일까지만 짚는다. 옮긴
     * 회차는 원래 날짜와 상관없이 새 시각으로 본다.
     */
    public List<ScheduleOccurrence> within(OffsetDateTime from, OffsetDateTime to) {
        List<ScheduleOccurrence> found = new ArrayList<>();
        if (schedule.startAt() == null || from == null || (to != null && !to.isAfter(from))) {
            return found;
        }
        LocalDate scanFrom = dayOf(from).minusDays(daySpan() + 1L);
        LocalDate scanTo = scanFrom.plusDays(scannedDays() + daySpan() + 1L);
        if (to != null && dayOf(to).isBefore(scanTo)) {
            scanTo = dayOf(to);
        }
        for (LocalDate day = scanFrom; !day.isAfter(scanTo); day = day.plusDays(1)) {
            if (startsCountedOccurrence(day) && keptInPlace(day)) {
                ScheduleOccurrence occurrence = inPlace(day);
                if (overlaps(occurrence, from, to)) {
                    found.add(occurrence);
                }
            }
        }
        for (OccurrenceOverride moved : validMoved()) {
            ScheduleOccurrence occurrence = movedOccurrence(moved);
            if (overlaps(occurrence, from, to)) {
                found.add(occurrence);
            }
        }
        found.sort(Comparator.comparing(
                        (ScheduleOccurrence occurrence) -> occurrence.startAt().toInstant())
                .thenComparing(ScheduleOccurrence::originalDate));
        return found;
    }

    /** {@code [from, to)}와 겹치는 첫 회차. {@code to}가 비었으면 "그때 이후 다음 회차"다. */
    public Optional<ScheduleOccurrence> firstWithin(OffsetDateTime from, OffsetDateTime to) {
        return within(from, to).stream().findFirst();
    }

    /** {@code [from, to)}에 회차가 하나라도 있는가. */
    public boolean anyWithin(OffsetDateTime from, OffsetDateTime to) {
        return firstWithin(from, to).isPresent();
    }

    /**
     * 기간을 가리킨 말이 짚는 회차 — 그 안의 첫 회차, 없으면(끝을 말했을 때) 그 뒤 첫 회차. 대상 카드와 AI 제안이 "이번
     * 회차"로 삼는 것이다. {@code from}이 비었으면 부르는 쪽이 지금을 넣는다.
     */
    public Optional<ScheduleOccurrence> pointedBy(OffsetDateTime from, OffsetDateTime to) {
        return firstWithin(from, to).or(() -> to == null ? Optional.empty() : firstWithin(from, null));
    }

    /**
     * 날짜를 말하지 않은 요청이 가리키는 "지금 회차" — {@code today}(사용자 시간대)를 포함해 그 뒤로 <b>시작하는</b> 첫
     * 회차(지운 회차는 건너뛴다). 계열이 이미 끝났으면 가장 최근 회차다. 옛 앱이 날짜 없이 보낸 하위 작업 체크가 이 회차에
     * 적힌다(2026-09-25 결정 Q-C).
     */
    public Optional<ScheduleOccurrence> current(LocalDate today) {
        OffsetDateTime dayStart = today.atStartOfDay(zone).toOffsetDateTime();
        Optional<ScheduleOccurrence> upcoming = within(dayStart, null).stream()
                .filter(occurrence -> !occurrence.date().isBefore(today))
                .findFirst();
        if (upcoming.isPresent()) {
            return upcoming;
        }
        List<ScheduleOccurrence> past =
                within(today.minusDays(scannedDays()).atStartOfDay(zone).toOffsetDateTime(), dayStart);
        return past.isEmpty() ? Optional.empty() : Optional.of(past.get(past.size() - 1));
    }

    /**
     * 원래 날짜가 {@code date}인 회차의 지금 모습(예외 반영). 그 날짜가 규칙의 회차가 아니거나 지운 회차면 빈 값이다.
     */
    public Optional<ScheduleOccurrence> occurrenceOn(LocalDate date) {
        if (!startsOn(date)) {
            return Optional.empty();
        }
        Optional<OccurrenceOverride> override = overrides.on(date);
        if (override.isPresent() && override.get().cancelled()) {
            return Optional.empty();
        }
        if (override.isPresent() && override.get().moved()) {
            return Optional.of(movedOccurrence(override.get()));
        }
        return Optional.of(inPlace(date));
    }

    /** 규칙의 첫 회차 날짜(예외를 보지 않는다). 첫날부터 {@value #MAX_SCANNED_DAYS}일 안에 없으면 빈 값이다. */
    public Optional<LocalDate> firstKey() {
        if (schedule.startAt() == null) {
            return Optional.empty();
        }
        LocalDate day = earliestDay();
        for (int offset = 0; offset <= scannedDays(); offset++, day = day.plusDays(1)) {
            if (startsCountedOccurrence(day)) {
                return Optional.of(day);
            }
        }
        return Optional.empty();
    }

    /** 규칙만으로 본 원래 회차(예외를 보지 않는다). 그 날짜가 회차가 아니면 빈 값이다. */
    public Optional<ScheduleOccurrence> original(LocalDate date) {
        return startsOn(date) ? Optional.of(occurrenceStartingOn(date)) : Optional.empty();
    }

    /**
     * 그 날 <b>시작하는</b> 회차가 규칙에 있는가 — 회차 예외의 키가 될 수 있는 날인가. 예외는 보지 않는다. 매월 31일 계열의
     * 9월 키는 9월 30일(당겨 맞춘 날)이다.
     */
    public boolean startsOn(LocalDate date) {
        return schedule.startAt() != null && startsCountedOccurrence(date);
    }

    /**
     * 그 시각이 원래 회차와 같은가 — 옮김이 뜻이 없는가. 종일은 길이가 0이어도 하루로 본다(종일 일정은 끝을 적지 않아도
     * 그날 하루다).
     */
    public boolean sameAsOriginal(LocalDate date, OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay) {
        Optional<ScheduleOccurrence> original = original(date);
        if (original.isEmpty() || startAt == null || allDay != schedule.allDay()) {
            return false;
        }
        return original.get().startAt().isEqual(startAt)
                && normalizedEnd(original.get().startAt(), original.get().endAt(), allDay)
                        .isEqual(normalizedEnd(startAt, endAt, allDay));
    }

    /** 옮긴 예외가 원래 회차와 같은 시각인가. 계열 시각이 바뀌어 옮긴 자리와 겹치게 된 경우다. */
    public boolean sameAsOriginal(OccurrenceOverride override) {
        return override.moved()
                && sameAsOriginal(override.date(), override.startAt(), override.endAt(), override.allDay());
    }

    /**
     * "이 회차만" 고칠 수 있는 회차인지 본다. 가져온 일정(읽기 전용)이면 {@link ReadOnlyScheduleException}, 반복 계열이
     * 아니면 {@link ScheduleNotRecurringException}, 그 날짜가 지금 규칙의 회차 시작일이 아니면
     * {@link OccurrenceNotFoundException}이다 — 설계의 검사 순서(409 → 422 → 404)와 같다.
     */
    public ScheduleOccurrences requireEditable(LocalDate date) {
        if (schedule.isReadOnly()) {
            throw new ReadOnlyScheduleException(schedule.id());
        }
        schedule.requireUserWritable();
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            throw new ScheduleNotRecurringException(schedule.id());
        }
        if (!startsOn(date)) {
            throw new OccurrenceNotFoundException(schedule.id(), date);
        }
        return this;
    }

    /** 옮긴 회차가 원래 날짜에서 {@value OccurrenceMoveTooFarException#MAX_DAYS}일 안에 있는지 본다. */
    public void requireWithinReach(OccurrenceOverride override) {
        if (!override.moved()) {
            return;
        }
        LocalDate movedTo = dayOf(override.startAt());
        if (Math.abs(ChronoUnit.DAYS.between(override.date(), movedTo)) > OccurrenceMoveTooFarException.MAX_DAYS) {
            throw new OccurrenceMoveTooFarException(override.date(), movedTo);
        }
    }

    /**
     * "이 회차만" 본문 — 그 회차의 모습 전체 — 을 원래 회차와 견줘 남길 예외. 다른 칸만 예외로 남기고, 전부 같으면 빈
     * 값(= 원래대로)이다. 같은지는 순간으로 견준다(오프셋 모양이 달라도 같은 순간이면 같다).
     *
     * <ul>
     *   <li>{@code startAt}이 비었으면 옮기지 않는다. {@code allDay}가 비었으면 계열의 것이다.
     *   <li>종일인데 끝이 없으면 계열 한 회차의 길이(없으면 하루)로 채운다. 종일이 아닌데 끝이 없거나 끝이 시작보다 앞서면
     *       일정 저장과 같은 예외다.
     *   <li>제목은 비었거나 계열과 같으면 예외가 아니다. 빈 글·255자 초과는 일정 제목과 같은 예외다.
     *   <li>장소는 비었거나 계열과 같으면 예외가 아니다. 빈 글은 "이 회차는 장소 없음"이다(계열에 장소가 있을 때만 뜻이 있다).
     * </ul>
     */
    public Optional<OccurrenceOverride> revision(
            LocalDate date,
            OffsetDateTime startAt,
            OffsetDateTime endAt,
            Boolean allDay,
            String title,
            String location) {
        OffsetDateTime movedStart = null;
        OffsetDateTime movedEnd = null;
        Boolean movedAllDay = null;
        if (startAt != null) {
            boolean dayLong = allDay != null ? allDay : schedule.allDay();
            OffsetDateTime end = endAt;
            if (end == null) {
                if (!dayLong) {
                    throw new ScheduleEndAtRequiredException();
                }
                end = allDayEndFor(startAt);
            }
            if (end.isBefore(startAt)) {
                throw new InvalidScheduleTimeRangeException();
            }
            if (!sameAsOriginal(date, startAt, end, dayLong)) {
                movedStart = startAt;
                movedEnd = end;
                movedAllDay = dayLong;
            }
        }
        return OccurrenceOverride.changed(
                date, movedStart, movedEnd, movedAllDay, revisedTitle(title), revisedLocation(location));
    }

    private String revisedTitle(String title) {
        if (title == null || title.equals(schedule.title())) {
            return null;
        }
        if (title.isBlank()) {
            throw new InvalidScheduleTitleException("must not be blank");
        }
        if (title.length() > MAX_TITLE_LENGTH) {
            throw new InvalidScheduleTitleException("must not exceed " + MAX_TITLE_LENGTH + " characters");
        }
        return title;
    }

    private String revisedLocation(String location) {
        if (location == null) {
            return null;
        }
        String series = schedule.location() == null ? "" : schedule.location();
        return location.equals(series) || (location.isBlank() && series.isBlank()) ? null : location;
    }

    /** 종일로 옮길 때 끝을 말하지 않았으면 채울 끝 — 계열 한 회차의 길이, 계열도 길이가 없으면 하루. */
    public OffsetDateTime allDayEndFor(OffsetDateTime startAt) {
        Duration length = length();
        if (!length.isZero()) {
            return startAt.plus(length);
        }
        return startAt.atZoneSameInstant(zone).plusDays(1).toOffsetDateTime();
    }

    /**
     * 옛 앱이 보낸 완료 날짜를 회차의 키로 맞춘다. 옛 앱은 회차의 시작일로 날짜를 만들어, 옮긴 회차를 체크하면 옮긴 날짜가
     * 온다. 받은 날이 규칙의 회차가 아니고, 새 시작일이 그날인 옮긴 회차가 정확히 하나면 그 회차의 원래 날짜로 바꾼다.
     * 그 밖에는 받은 그대로다.
     */
    public LocalDate completionKeyFor(LocalDate received) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE || startsOn(received)) {
            return received;
        }
        List<OccurrenceOverride> landed = validMoved().stream()
                .filter(moved -> dayOf(moved.startAt()).equals(received))
                .toList();
        return landed.size() == 1 ? landed.get(0).date() : received;
    }

    /** 회차 하나의 길이. 끝이 없거나 시작보다 앞서면 0이다. */
    public Duration length() {
        OffsetDateTime start = schedule.startAt();
        OffsetDateTime end = schedule.endAt();
        return end == null || start == null || end.isBefore(start) ? Duration.ZERO : Duration.between(start, end);
    }

    /** 제자리 원래 회차가 그날을 덮으면 그 원래 날짜. 반복 종료일 뒤인 날은 덮지 않는다(앱과 같다). */
    private Optional<LocalDate> originalCovering(LocalDate day) {
        if (day.isBefore(earliestDay())) {
            return Optional.empty();
        }
        if (schedule.recurrenceEndAt() != null && day.isAfter(dayOf(schedule.recurrenceEndAt()))) {
            return Optional.empty();
        }
        for (int offset = 0; offset <= daySpan(); offset++) {
            LocalDate candidate = day.minusDays(offset);
            if (startsOccurrence(candidate) && keptInPlace(candidate)) {
                return Optional.of(candidate);
            }
        }
        return Optional.empty();
    }

    /** 옮긴 회차 중 그날을 덮는 것의 원래 날짜. 여럿이면 원래 날짜가 이른 것이다. */
    private Optional<LocalDate> movedCovering(LocalDate day) {
        return validMoved().stream()
                .filter(moved -> !day.isBefore(dayOf(moved.startAt()))
                        && !day.isAfter(lastDayOf(moved.startAt(), movedEnd(moved))))
                .map(OccurrenceOverride::date)
                .findFirst();
    }

    /** 키가 지금 규칙의 회차인 옮긴 예외. */
    private List<OccurrenceOverride> validMoved() {
        return overrides.moved().stream()
                .filter(moved -> startsOn(moved.date()))
                .toList();
    }

    /** 그 날 시작하는 원래 회차가 제자리에 있는가 — 지우지도 옮기지도 않았는가. */
    private boolean keptInPlace(LocalDate day) {
        return overrides
                .on(day)
                .map(override -> !override.cancelled() && !override.moved())
                .orElse(true);
    }

    /** 제자리 회차. 이름·장소만 바꾼 예외가 있으면 그것을 얹는다. */
    private ScheduleOccurrence inPlace(LocalDate day) {
        ScheduleOccurrence occurrence = occurrenceStartingOn(day);
        return overrides
                .on(day)
                .map(override -> new ScheduleOccurrence(
                        schedule,
                        occurrence.startAt(),
                        occurrence.endAt(),
                        day,
                        day,
                        schedule.allDay(),
                        override.title() != null ? override.title() : schedule.title(),
                        override.location() != null ? blankToNull(override.location()) : schedule.location(),
                        false,
                        true))
                .orElse(occurrence);
    }

    private ScheduleOccurrence movedOccurrence(OccurrenceOverride moved) {
        OffsetDateTime start = moved.startAt();
        return new ScheduleOccurrence(
                schedule,
                start,
                movedEnd(moved),
                dayOf(start),
                moved.date(),
                Boolean.TRUE.equals(moved.allDay()),
                moved.title() != null ? moved.title() : schedule.title(),
                moved.location() != null ? blankToNull(moved.location()) : schedule.location(),
                true,
                true);
    }

    private static OffsetDateTime movedEnd(OccurrenceOverride moved) {
        return moved.endAt() != null ? moved.endAt() : moved.startAt();
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private OffsetDateTime normalizedEnd(OffsetDateTime start, OffsetDateTime end, boolean allDay) {
        OffsetDateTime given = end == null ? start : end;
        if (allDay && !given.isAfter(start)) {
            return start.atZoneSameInstant(zone).plusDays(1).toOffsetDateTime();
        }
        return given;
    }

    /**
     * 그 날 <b>시작하는</b> 회차가 있는가. 반복 계열은 {@link #startsOccurrence}에 반복 종료일을 더하고, 반복하지 않는
     * 일정은 첫날과 며칠째 회차의 날이다.
     */
    private boolean startsCountedOccurrence(LocalDate day) {
        if (schedule.recurrence() == ScheduleRecurrence.NONE) {
            long elapsed = ChronoUnit.DAYS.between(firstDay(), day);
            return day.equals(firstDay())
                    || (elapsed > 0 && schedule.milestoneDays().contains((int) elapsed));
        }
        if (schedule.recurrenceEndAt() != null && day.isAfter(dayOf(schedule.recurrenceEndAt()))) {
            return false;
        }
        return startsOccurrence(day);
    }

    /**
     * 그 날 시작하는 회차. 시작은 계열 첫 회차와 같은 벽시계 시각이다. 오프셋은 계열의 시작과 맞춘다 — 순간은 같고, 같은
     * 응답의 다른 시각 칸과 같은 모양으로 나간다.
     */
    private ScheduleOccurrence occurrenceStartingOn(LocalDate day) {
        if (lunarRule()) {
            OffsetDateTime start = lunarStartOn(day).orElse(schedule.startAt());
            return new ScheduleOccurrence(schedule, start, start.plus(length()), day);
        }
        ZonedDateTime first = schedule.startAt().atZoneSameInstant(zone);
        OffsetDateTime start = day.equals(first.toLocalDate())
                ? schedule.startAt()
                : day.atTime(wallClock(first))
                        .atZone(zone)
                        .toOffsetDateTime()
                        .withOffsetSameInstant(schedule.startAt().getOffset());
        return new ScheduleOccurrence(schedule, start, start.plus(length()), day);
    }

    private static LocalTime wallClock(ZonedDateTime first) {
        return first.toLocalTime();
    }

    private boolean overlaps(ScheduleOccurrence occurrence, OffsetDateTime from, OffsetDateTime to) {
        OffsetDateTime start = occurrence.startAt();
        return (to == null || start.isBefore(to))
                && (!start.isBefore(from) || occurrence.endAt().isAfter(from));
    }

    private boolean startsOccurrence(LocalDate day) {
        LocalDate firstDay = firstDay();
        if (day.isBefore(earliestDay())) {
            return false;
        }
        if (lunarRule()) {
            return lunarStartOn(day).isPresent();
        }
        return switch (schedule.recurrence()) {
            case NONE -> day.equals(firstDay);
            case DAILY -> true;
            case WEEKLY -> schedule.recurrenceWeekdays().isEmpty()
                    ? ChronoUnit.DAYS.between(firstDay, day) % 7 == 0
                    : schedule.recurrenceWeekdays().contains(day.getDayOfWeek().getValue());
            case MONTHLY -> day.getDayOfMonth() == dayOfMonthClampedTo(day);
            case YEARLY -> day.getMonth() == firstDay.getMonth() && day.getDayOfMonth() == dayOfMonthClampedTo(day);
        };
    }

    /** 첫날의 날짜를 그 달에 맞춘다. 31일은 30일까지인 달에서 30일이다. */
    private int dayOfMonthClampedTo(LocalDate month) {
        return Math.min(firstDay().getDayOfMonth(), month.lengthOfMonth());
    }

    private LocalDate firstDay() {
        return dayOf(schedule.startAt());
    }

    /**
     * 일정이 차지하는 마지막 날. 끝이 자정 정각이면 그 전날까지로 본다 — 종일 일정은 다음 날 0시에 끝나도록 저장된다.
     */
    private LocalDate lastDay() {
        return lastDayOf(schedule.startAt(), schedule.endAt());
    }

    /** 시작과 끝이 차지하는 마지막 날. 옮긴 회차도 같은 규칙이다. */
    private LocalDate lastDayOf(OffsetDateTime start, OffsetDateTime end) {
        if (end == null || !end.isAfter(start)) {
            return dayOf(start);
        }
        ZonedDateTime local = end.atZoneSameInstant(zone);
        return local.toLocalTime().equals(LocalTime.MIDNIGHT)
                ? end.minusSeconds(1).atZoneSameInstant(zone).toLocalDate()
                : local.toLocalDate();
    }

    /** 일정이 걸치는 날 수 - 1. 하루짜리면 0이다. */
    private int daySpan() {
        return (int) Math.max(0, ChronoUnit.DAYS.between(firstDay(), lastDay()));
    }

    /**
     * 회차가 있을 수 있는 가장 이른 날. 처음 해를 적은 매년 기념일은 그 해의 같은 월·일이다(등록한 해보다 앞설 때만).
     * 그 해에 없는 날(2월 29일)은 앱의 달력처럼 다음 날로 넘어간다.
     */
    private LocalDate earliestDay() {
        LocalDate firstDay = firstDay();
        Integer sinceYear = schedule.anniversarySinceYear();
        if (lunarRule()) {
            return sinceYear == null ? firstDay : lunarEarliestDay(firstDay, sinceYear);
        }
        if (schedule.recurrence() != ScheduleRecurrence.YEARLY
                || sinceYear == null
                || sinceYear >= firstDay.getYear()) {
            return firstDay;
        }
        return LocalDate.of(sinceYear, firstDay.getMonth(), 1).plusDays(firstDay.getDayOfMonth() - 1L);
    }

    /** 음력으로 도는 계열인가 — 음력 곁 줄이 있는 매월·매년. */
    private boolean lunarRule() {
        return schedule.lunar() != null
                && (schedule.recurrence() == ScheduleRecurrence.MONTHLY
                        || schedule.recurrence() == ScheduleRecurrence.YEARLY);
    }

    private int scannedDays() {
        return lunarRule() ? MAX_SCANNED_DAYS_LUNAR : MAX_SCANNED_DAYS;
    }

    /**
     * 그 날(보는 사람 시간대)에 시작하는 음력 회차의 시작. 음력 날은 일정 시간대의 양력 날로 짚고, 시작은 그 날에 첫 회차의 벽시계 시각(일정
     * 시간대)이다. 두 시간대가 다르면 일정 시간대의 앞뒤 이틀까지 본다(시차는 하루를 조금 넘는다).
     */
    private Optional<OffsetDateTime> lunarStartOn(LocalDate day) {
        ZoneId home = schedule.timezone();
        LocalTime clock = schedule.startAt().atZoneSameInstant(home).toLocalTime();
        int reach = home.equals(zone) ? 0 : 2;
        for (int shift = -reach; shift <= reach; shift++) {
            LocalDate local = day.plusDays(shift);
            if (!lunarLandsOn(local)) {
                continue;
            }
            OffsetDateTime start =
                    local.equals(schedule.startAt().atZoneSameInstant(home).toLocalDate())
                            ? schedule.startAt()
                            : local.atTime(clock)
                                    .atZone(home)
                                    .toOffsetDateTime()
                                    .withOffsetSameInstant(schedule.startAt().getOffset());
            if (dayOf(start).equals(day)) {
                return Optional.of(start);
            }
        }
        return Optional.empty();
    }

    /** 그 양력 날(일정 시간대)에 음력 회차가 있는가. */
    private boolean lunarLandsOn(LocalDate local) {
        ScheduleLunar lunar = schedule.lunar();
        return schedule.recurrence() == ScheduleRecurrence.YEARLY ? lunar.yearlyOn(local) : lunar.monthlyOn(local);
    }

    /**
     * 처음 해를 적은 음력 매년 기념일의 가장 이른 날 — 처음 해(음력 해)의 회차. 그 해가 자료보다 앞이면 자료의 첫 해부터 찾는다. 등록한 해보다
     * 앞설 때만이다.
     */
    private LocalDate lunarEarliestDay(LocalDate firstDay, int sinceYear) {
        if (schedule.recurrence() != ScheduleRecurrence.YEARLY) {
            return firstDay;
        }
        ScheduleLunar lunar = schedule.lunar();
        ZoneId home = schedule.timezone();
        Optional<Integer> startYear =
                lunar.lunarYearOf(schedule.startAt().atZoneSameInstant(home).toLocalDate());
        if (startYear.isEmpty() || sinceYear >= startYear.get()) {
            return firstDay;
        }
        LocalTime clock = schedule.startAt().atZoneSameInstant(home).toLocalTime();
        for (int year = Math.max(sinceYear, lunar.firstYear()); year < startYear.get(); year++) {
            Optional<LocalDate> local = lunar.yearlyIn(year);
            if (local.isPresent()) {
                return dayOf(local.get().atTime(clock).atZone(home).toOffsetDateTime());
            }
        }
        return firstDay;
    }

    private LocalDate dayOf(OffsetDateTime moment) {
        return moment.atZoneSameInstant(zone).toLocalDate();
    }
}
