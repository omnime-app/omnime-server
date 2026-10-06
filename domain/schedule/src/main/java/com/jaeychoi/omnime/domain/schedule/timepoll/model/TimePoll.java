package com.jaeychoi.omnime.domain.schedule.timepoll.model;

import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

import com.jaeychoi.omnime.domain.schedule.exception.InvalidTimezoneException;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.team.TeamAudience;
import com.jaeychoi.omnime.domain.schedule.team.TeamCategoryType;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.usecase.CreateTimePoll;
import com.jaeychoi.omnime.support.common.UuidV7;

/**
 * 모임 일정 시간 정하기의 투표 하나(설계: 모임 일정 시간 정하기 서버 설계 2026-10-06). 일정과 따로 둔 기록이라 모으는 동안에는 누구의
 * 캘린더에도 없다. 만든 사람이 정하는 순간 모임 일정이 된다.
 *
 * <p><b>날짜·시각은 투표 시간대({@code timezone}, 만든 사람의 것)로 읽는다.</b> "오후 6시~10시"는 만든 사람의 저녁이다. 후보 칸은
 * 시간대 투표면 고른 날마다 가능한 시간 안의 30분 칸 시작 시각, 하루 종일 투표면 고른 날 하나하나다({@link #candidates}).
 *
 * <p>만들기 규칙(설계 4절 ①)은 {@link #create}가 지킨다 — 날짜 1~28일·오늘 이후, 30분 경계, 소요 ≤ 가능한 시간, 이어진 날, 마감.
 * 멤버·모임·대상·만든 사람의 답은 {@link CreateTimePoll}이 본다.
 *
 * @param dates 날짜 선택이면 고른 날(이른 차례), 기간 선택이면 비어 있다
 * @param reminderMinutesBeforeList 정할 때 일정으로 옮기는 미리 알림(일정과 같은 규칙), 작은 차례
 * @param scheduleId 정했으면 만든 일정
 * @param remindedAt 만든 사람이 마지막으로 다시 알린 때(하루 한 번)
 * @param nudgedAt 마감 뒤 만든 사람에게 "확정해 주세요"를 마지막으로 알린 때(정기 작업, 하루 한 번)
 */
public record TimePoll(
        UUID id,
        UUID teamId,
        UUID createdBy,
        String title,
        TeamCategoryType categoryType,
        TeamAudience audience,
        boolean applyOpen,
        TimePollUnit unit,
        TimePollDateMode dateMode,
        List<LocalDate> dates,
        LocalDate rangeStart,
        LocalDate rangeEnd,
        LocalTime windowStart,
        LocalTime windowEnd,
        Integer durationMinutes,
        Integer durationDays,
        ZoneId timezone,
        Instant deadlineAt,
        String location,
        String notes,
        List<Integer> reminderMinutesBeforeList,
        TimePollStatus status,
        TimePollCloseReason closeReason,
        Instant closedAt,
        UUID scheduleId,
        Instant decidedAt,
        Instant remindedAt,
        Instant nudgedAt,
        Instant createdAt,
        Instant updatedAt) {

    /** 후보 날짜의 최대 수 — 날짜 선택은 고른 날 수, 기간 선택은 기간 길이다. */
    public static final int MAX_DAYS = 28;

    /** 칸 하나의 길이(분). 가능한 시간과 소요 시간은 이 단위다. */
    public static final int SLOT_MINUTES = 30;

    /** 마감을 비웠을 때 첫 날짜 전날의 이 시각(투표 시간대). */
    public static final LocalTime DEFAULT_DEADLINE_TIME = LocalTime.of(21, 0);
    /** 기본 마감이 이미 지났을 때 첫 후보 시작보다 이만큼 앞에서 마감한다. */
    public static final Duration DEFAULT_DEADLINE_FALLBACK = Duration.ofHours(1);

    private static final int MINUTES_PER_DAY = 24 * 60;

    public TimePoll {
        dates = dates == null ? List.of() : List.copyOf(new TreeSet<>(dates));
        reminderMinutesBeforeList =
                reminderMinutesBeforeList == null ? List.of() : List.copyOf(new TreeSet<>(reminderMinutesBeforeList));
    }

    /**
     * 만든다. 물어본 사람이 만든 사람뿐이면 {@link CreateTimePoll}이 곧바로 마감한다.
     *
     * @throws InvalidTimePollException 성격·날짜·가능한 시간·소요·마감이 규칙에 맞지 않는다(400)
     * @throws InvalidTimezoneException 시간대 이름이 틀렸다(400)
     */
    public static TimePoll create(
            UUID creatorId, UUID teamId, NewTimePoll input, TeamAudience audience, boolean applyOpen, Instant now) {
        if (input.categoryType() != TeamCategoryType.PLAIN && input.categoryType() != TeamCategoryType.ITINERARY) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.CATEGORY);
        }
        ZoneId zone = zoneOf(input.timezone());
        LocalDate today = LocalDate.ofInstant(now, zone);
        TimePollDateMode mode = input.dateMode();
        List<LocalDate> chosen = mode == TimePollDateMode.DATES ? List.copyOf(new TreeSet<>(input.dates())) : List.of();
        LocalDate rangeStart = mode == TimePollDateMode.RANGE ? input.rangeStart() : null;
        LocalDate rangeEnd = mode == TimePollDateMode.RANGE ? input.rangeEnd() : null;
        requireDates(mode, chosen, rangeStart, rangeEnd, today);
        boolean time = input.unit() == TimePollUnit.TIME;
        TimePoll drafted = new TimePoll(
                UuidV7.generate(now),
                teamId,
                creatorId,
                input.title(),
                input.categoryType(),
                audience,
                applyOpen,
                input.unit(),
                mode,
                chosen,
                rangeStart,
                rangeEnd,
                time ? input.windowStart() : null,
                time ? input.windowEnd() : null,
                time ? input.durationMinutes() : null,
                time ? null : input.durationDays(),
                zone,
                Instant.EPOCH,
                blankToNull(input.location()),
                blankToNull(input.notes()),
                Schedule.normalizeReminders(input.reminderMinutesBeforeList()),
                TimePollStatus.OPEN,
                null,
                null,
                null,
                null,
                null,
                null,
                now,
                now);
        if (time) {
            drafted.requireTimeWindow();
        } else {
            drafted.requireDayRun();
        }
        Instant deadline = input.deadlineAt() == null ? drafted.defaultDeadline(now) : input.deadlineAt();
        if (!deadline.isAfter(now) || !deadline.isBefore(drafted.firstStart())) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.DEADLINE_INVALID);
        }
        return drafted.withDeadline(deadline);
    }

    /** 후보 날짜, 이른 차례. 날짜 선택이면 고른 날, 기간 선택이면 첫날부터 끝날까지. */
    public List<LocalDate> days() {
        if (dateMode == TimePollDateMode.DATES) {
            return dates;
        }
        return rangeStart.datesUntil(rangeEnd.plusDays(1)).toList();
    }

    /** 가능한 시간의 길이(분). 하루 종일 투표면 하루다. */
    public int windowMinutes() {
        if (unit == TimePollUnit.DAY) {
            return MINUTES_PER_DAY;
        }
        return minuteOfEnd(windowEnd) - minuteOf(windowStart);
    }

    /** 후보 칸 전부, 이른 차례. 시간대 투표는 날마다 가능한 시간 안의 30분 칸 시작, 하루 종일 투표는 날 하나하나다. */
    public List<TimePollCell> candidates() {
        if (unit == TimePollUnit.DAY) {
            return days().stream().map(TimePollCell::day).toList();
        }
        List<TimePollCell> cells = new ArrayList<>();
        int slots = windowMinutes() / SLOT_MINUTES;
        for (LocalDate day : days()) {
            ZonedDateTime first = day.atTime(windowStart).atZone(timezone);
            for (int index = 0; index < slots; index++) {
                cells.add(TimePollCell.slot(
                        first.plusMinutes((long) index * SLOT_MINUTES).toInstant()));
            }
        }
        return cells;
    }

    /** 이 칸이 후보 안인가 — 시간대 투표는 고른 날·가능한 시간 안의 30분 칸 시작, 하루 종일 투표는 고른 날. */
    public boolean offers(TimePollCell cell) {
        if (unit == TimePollUnit.DAY) {
            return cell.day() != null && days().contains(cell.day());
        }
        if (cell.slotStart() == null) {
            return false;
        }
        ZonedDateTime at = cell.slotStart().atZone(timezone);
        if (!days().contains(at.toLocalDate())) {
            return false;
        }
        int offset = minuteOf(at.toLocalTime()) - minuteOf(windowStart);
        return at.getSecond() == 0
                && at.getNano() == 0
                && offset >= 0
                && offset % SLOT_MINUTES == 0
                && offset + SLOT_MINUTES <= windowMinutes();
    }

    /** 첫 후보의 시작 — 시간대 투표는 첫 날의 가능한 시간 시작, 하루 종일 투표는 첫 날 0시(투표 시간대). 마감은 이보다 앞이다. */
    public Instant firstStart() {
        return startOf(days().getFirst());
    }

    /** 마지막 후보 날의 시작 — 모임이 끝나는 때보다 뒤면 받지 않는다. */
    public Instant lastStart() {
        return startOf(days().getLast());
    }

    public boolean isOpen() {
        return status == TimePollStatus.OPEN;
    }

    /** 마감한다. */
    public TimePoll closed(TimePollCloseReason reason, Instant at) {
        return copy(TimePollStatus.CLOSED, reason, at, scheduleId, decidedAt, remindedAt, deadlineAt, at);
    }

    /** 정했다 — 만든 일정을 단다. */
    public TimePoll decided(UUID schedule, Instant at) {
        return copy(TimePollStatus.DECIDED, closeReason, closedAt, schedule, at, remindedAt, deadlineAt, at);
    }

    /** 그만 모았다. 모으는 중에 그만두면 그때가 닫힌 때다(마감 까닭은 없다). */
    public TimePoll canceled(Instant at) {
        return copy(
                TimePollStatus.CANCELED,
                closeReason,
                closedAt == null ? at : closedAt,
                scheduleId,
                decidedAt,
                remindedAt,
                deadlineAt,
                at);
    }

    /** 다른 날짜로 다시 물어 새 투표로 갈음했다 — 그만 모은 것과 같은 상태에 까닭 {@link TimePollCloseReason#REPLACED}를 단다. */
    public TimePoll replaced(Instant at) {
        return copy(
                TimePollStatus.CANCELED,
                TimePollCloseReason.REPLACED,
                closedAt == null ? at : closedAt,
                scheduleId,
                decidedAt,
                remindedAt,
                deadlineAt,
                at);
    }

    /** 다시 알렸다. */
    public TimePoll reminded(Instant at) {
        return copy(status, closeReason, closedAt, scheduleId, decidedAt, at, deadlineAt, at);
    }

    /** 첫 후보가 시작해 정하지 않은 채 닫혔다(정기 작업). 닫힌 때는 마감한 때 그대로다. */
    public TimePoll expired(Instant at) {
        return copy(TimePollStatus.EXPIRED, closeReason, closedAt, scheduleId, decidedAt, remindedAt, deadlineAt, at);
    }

    /** 마감 뒤 만든 사람에게 "확정해 주세요"를 알렸다(정기 작업). */
    public TimePoll nudged(Instant at) {
        return new TimePoll(
                id,
                teamId,
                createdBy,
                title,
                categoryType,
                audience,
                applyOpen,
                unit,
                dateMode,
                dates,
                rangeStart,
                rangeEnd,
                windowStart,
                windowEnd,
                durationMinutes,
                durationDays,
                timezone,
                deadlineAt,
                location,
                notes,
                reminderMinutesBeforeList,
                status,
                closeReason,
                closedAt,
                scheduleId,
                decidedAt,
                remindedAt,
                at,
                createdAt,
                at);
    }

    /**
     * 마감 시각을 바꾼다(설계 6절 {@code PATCH}) — 지금보다 뒤, 첫 후보 시작보다 앞이어야 한다. 날짜·시간은 바꾸지 않는다.
     *
     * @throws InvalidTimePollException 마감이 그 사이가 아니다(DEADLINE_INVALID)
     */
    public TimePoll rescheduled(Instant deadline, Instant now) {
        if (deadline == null || !deadline.isAfter(now) || !deadline.isBefore(firstStart())) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.DEADLINE_INVALID);
        }
        return copy(status, closeReason, closedAt, scheduleId, decidedAt, remindedAt, deadline, now);
    }

    /**
     * 정할 수 있는 묶음 전부, 이른 차례(설계 5절). 시간대 투표는 날마다 가능한 시간 안에서 소요 시간이 들어가는 30분 간격의 시작마다
     * 하나, 하루 종일 투표는 후보 안에서 이어진 소요 일수만큼의 날마다 하나다(날짜 선택이면 고른 날끼리 이어져야 한다).
     */
    public List<TimePollBlock> blocks() {
        List<TimePollBlock> blocks = new ArrayList<>();
        if (unit == TimePollUnit.DAY) {
            List<LocalDate> days = days();
            for (int first = 0; first + durationDays <= days.size(); first++) {
                LocalDate start = days.get(first);
                if (start.plusDays(durationDays - 1L).equals(days.get(first + durationDays - 1))) {
                    blocks.add(new TimePollBlock(start.datesUntil(start.plusDays(durationDays))
                            .map(TimePollCell::day)
                            .toList()));
                }
            }
            return blocks;
        }
        int slotsPerDay = windowMinutes() / SLOT_MINUTES;
        int slotsPerBlock = durationMinutes / SLOT_MINUTES;
        for (LocalDate day : days()) {
            ZonedDateTime first = day.atTime(windowStart).atZone(timezone);
            for (int start = 0; start + slotsPerBlock <= slotsPerDay; start++) {
                List<TimePollCell> cells = new ArrayList<>();
                for (int index = start; index < start + slotsPerBlock; index++) {
                    cells.add(TimePollCell.slot(
                            first.plusMinutes((long) index * SLOT_MINUTES).toInstant()));
                }
                blocks.add(new TimePollBlock(cells));
            }
        }
        return blocks;
    }

    /** 이 칸에서 시작하는 묶음. 후보 밖이거나 소요가 들어가지 않으면 비어 있다. */
    public Optional<TimePollBlock> blockAt(TimePollCell start) {
        return blocks().stream().filter(block -> block.start().equals(start)).findFirst();
    }

    /**
     * 묶음이 일정으로 차지하는 때 — 시간대 투표는 시작부터 소요 시간만큼, 하루 종일 투표는 첫날 0시부터 마지막 날 다음 날 0시까지(투표
     * 시간대).
     */
    public OffsetDateTime startOf(TimePollBlock block) {
        return unit == TimePollUnit.TIME
                ? block.start().slotStart().atZone(timezone).toOffsetDateTime()
                : block.start().day().atStartOfDay(timezone).toOffsetDateTime();
    }

    /** {@link #startOf}의 끝. */
    public OffsetDateTime endOf(TimePollBlock block) {
        return unit == TimePollUnit.TIME
                ? startOf(block)
                        .atZoneSameInstant(timezone)
                        .plusMinutes(durationMinutes)
                        .toOffsetDateTime()
                : block.last().day().plusDays(1).atStartOfDay(timezone).toOffsetDateTime();
    }

    private TimePoll withDeadline(Instant deadline) {
        return copy(status, closeReason, closedAt, scheduleId, decidedAt, remindedAt, deadline, updatedAt);
    }

    private TimePoll copy(
            TimePollStatus nextStatus,
            TimePollCloseReason nextReason,
            Instant nextClosedAt,
            UUID nextScheduleId,
            Instant nextDecidedAt,
            Instant nextRemindedAt,
            Instant nextDeadline,
            Instant nextUpdatedAt) {
        return new TimePoll(
                id,
                teamId,
                createdBy,
                title,
                categoryType,
                audience,
                applyOpen,
                unit,
                dateMode,
                dates,
                rangeStart,
                rangeEnd,
                windowStart,
                windowEnd,
                durationMinutes,
                durationDays,
                timezone,
                nextDeadline,
                location,
                notes,
                reminderMinutesBeforeList,
                nextStatus,
                nextReason,
                nextClosedAt,
                nextScheduleId,
                nextDecidedAt,
                nextRemindedAt,
                nudgedAt,
                createdAt,
                nextUpdatedAt);
    }

    private Instant startOf(LocalDate day) {
        return unit == TimePollUnit.TIME
                ? day.atTime(windowStart).atZone(timezone).toInstant()
                : day.atStartOfDay(timezone).toInstant();
    }

    /**
     * 첫 날짜 전날 21:00(투표 시간대). 그 시각이 이미 지났으면(오늘·내일이 첫날인데 밤늦게 만듦) 첫 후보 시작 한 시간 전으로
     * 물러선다 — 마감을 정하지 않은 사람에게 "마감이 잘못됐어요"를 돌려주면 고칠 길을 모른다. 그것도 지났으면 그대로 두어
     * 검사가 막는다(첫 후보가 너무 가깝다).
     */
    private Instant defaultDeadline(Instant now) {
        Instant eveningBefore = days().getFirst()
                .minusDays(1)
                .atTime(DEFAULT_DEADLINE_TIME)
                .atZone(timezone)
                .toInstant();
        if (eveningBefore.isAfter(now)) {
            return eveningBefore;
        }
        return firstStart().minus(DEFAULT_DEADLINE_FALLBACK);
    }

    private static void requireDates(
            TimePollDateMode mode, List<LocalDate> chosen, LocalDate start, LocalDate end, LocalDate today) {
        if (mode == null) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.DATES_INVALID);
        }
        if (mode == TimePollDateMode.DATES) {
            if (chosen.isEmpty() || chosen.getFirst().isBefore(today)) {
                throw new InvalidTimePollException(InvalidTimePollException.Reason.DATES_INVALID);
            }
            if (chosen.size() > MAX_DAYS) {
                throw new InvalidTimePollException(InvalidTimePollException.Reason.RANGE_TOO_LONG);
            }
            return;
        }
        if (start == null || end == null || end.isBefore(start) || start.isBefore(today)) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.DATES_INVALID);
        }
        if (start.plusDays(MAX_DAYS).isBefore(end.plusDays(1))) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.RANGE_TOO_LONG);
        }
    }

    /** 가능한 시간은 30분 경계이고 시작 &lt; 끝, 소요 시간은 30분 단위이고 가능한 시간보다 길지 않다. */
    private void requireTimeWindow() {
        if (windowStart == null
                || windowEnd == null
                || durationMinutes == null
                || !onBoundary(windowStart)
                || !onBoundary(windowEnd)
                || minuteOfEnd(windowEnd) <= minuteOf(windowStart)
                || durationMinutes <= 0
                || durationMinutes % SLOT_MINUTES != 0
                || durationMinutes > windowMinutes()) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.INVALID_WINDOW);
        }
    }

    /** 소요 일수는 1~28이고, 후보 안에 그만큼 이어진 날이 있다(날짜 선택이면 고른 날 중에서). */
    private void requireDayRun() {
        if (durationDays == null || durationDays < 1 || durationDays > MAX_DAYS || longestRun() < durationDays) {
            throw new InvalidTimePollException(InvalidTimePollException.Reason.INVALID_WINDOW);
        }
    }

    private int longestRun() {
        int longest = 0;
        int run = 0;
        LocalDate previous = null;
        for (LocalDate day : days()) {
            run = previous != null && previous.plusDays(1).equals(day) ? run + 1 : 1;
            longest = Math.max(longest, run);
            previous = day;
        }
        return longest;
    }

    private static boolean onBoundary(LocalTime time) {
        return time.getSecond() == 0 && time.getNano() == 0 && time.getMinute() % SLOT_MINUTES == 0;
    }

    private static int minuteOf(LocalTime time) {
        return time.getHour() * 60 + time.getMinute();
    }

    /** 끝 00:00은 자정(24:00)이다. */
    private static int minuteOfEnd(LocalTime time) {
        return time.equals(LocalTime.MIDNIGHT) ? MINUTES_PER_DAY : minuteOf(time);
    }

    private static ZoneId zoneOf(String timezone) {
        if (timezone == null) {
            throw new InvalidTimezoneException(null, null);
        }
        try {
            return ZoneId.of(timezone);
        } catch (DateTimeException e) {
            throw new InvalidTimezoneException(timezone, e);
        }
    }

    private static String blankToNull(String text) {
        return text == null || text.isBlank() ? null : text;
    }

    /** 후보 칸 집합 — 답의 칸을 견줄 때 쓴다. */
    public Set<TimePollCell> candidateSet() {
        return Set.copyOf(candidates());
    }
}
