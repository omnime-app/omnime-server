package com.jaeychoi.omnime.app.api.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Stream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import com.jaeychoi.omnime.domain.interpretation.proposal.DraftCategoryKind;
import com.jaeychoi.omnime.domain.interpretation.proposal.DraftRecurrence;
import com.jaeychoi.omnime.domain.interpretation.proposal.InterpretationTrace;
import com.jaeychoi.omnime.domain.interpretation.proposal.ProposalType;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleDraft;
import com.jaeychoi.omnime.domain.interpretation.proposal.ScheduleProposal;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.CancelOccurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.InMemoryScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.occurrence.ReviseOccurrence;
import com.jaeychoi.omnime.domain.schedule.usecase.DeleteSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.GetSchedule;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleCategoryOwnership;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;
import com.jaeychoi.omnime.domain.schedule.usecase.UpdateSchedule;

/**
 * <b>반복하지 않는 일정</b>에 수락한 변경이 무엇으로 저장되는지 — 대상 모양 다섯 × 변경 모양 스물을 모두 돌린다. 제안은 맞았는데 서버가
 * 다르게 옮긴 일(2026-09-29, 종일 하루에 "1시로"가 이틀짜리 종일이 됐다)이 다시 나지 않게, 모든 칸의 결과를 한 표로 고정한다.
 *
 * <p>칸마다 둘째 값이 <b>판정</b>이다.
 *
 * <ul>
 *   <li>{@code 규칙} — 코드·문서에 적힌 규칙에서 나오는 값이다(날짜만 → 시각·길이를 지킨다, 시각만 → 날짜를 지킨다, 끝을 말하지 않으면
 *       길이를 지킨다, 종일↔시각 있는 일정을 건너면 길이를 지키지 않는다 — 종일로 가면 그날 하루, 시각이 생기면 끝을 말하지 않은 한 한
 *       시간, 종일 일정의 분 이동은 {@code allDay:false} 없이는 거절).
 *   <li>{@code 정해지지 않음} — 규칙이 이 모양을 말하지 않는다. 지금 동작을 적어 둘 뿐 옳다고 정한 것이 아니다. 기획 결정이 나면 이
 *       칸을 고친다.
 * </ul>
 *
 * <p>결과는 <b>일정 자신의 시간대(서울) 벽시계</b>로 적는다 — {@code "09-30 13:00~09-30 14:00"}, 종일이면 뒤에 {@code 종일}, 거절이면
 * {@code 거절 예외이름}.
 */
class ProposalScheduleMutatorMatrixTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter CELL = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private static final String RULE = "규칙";
    private static final String UNDECIDED = "정해지지 않음";

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryScheduleOccurrenceOverrides overrides = new InMemoryScheduleOccurrenceOverrides(schedules);
    private final ScheduleSharingParts sharing = ScheduleSharingParts.over(schedules);
    private final ProposalScheduleMutator mutator = new ProposalScheduleMutator(
            new GetSchedule(schedules),
            new UpdateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll()),
            new DeleteSchedule(schedules),
            null,
            null,
            overrides,
            new ReviseOccurrence(overrides),
            new CancelOccurrence(overrides),
            userId -> SEOUL,
            java.time.Clock.systemUTC(),
            sharing.access(),
            sharing.update(),
            sharing.edit(),
            sharing.courseEditor());

    // ---------------------------------------------------------------- 대상 모양

    /** 대상 모양. 모두 서울 시간대의 일정이다. */
    enum Target {
        /** 9/30 10:00~11:00, 한 시간. */
        TIMED("2026-09-30T10:00+09:00", "2026-09-30T11:00+09:00", false),
        /** 9/30 22:00~10/1 01:00, 자정을 넘는 세 시간. */
        OVERNIGHT("2026-09-30T22:00+09:00", "2026-10-01T01:00+09:00", false),
        /** 9/30 10:00~10/2 18:00, 여러 날에 걸친 시각 있는 일정. */
        MULTI_DAY("2026-09-30T10:00+09:00", "2026-10-02T18:00+09:00", false),
        /** 9/30 하루 종일(0시~다음 날 0시, 앱이 저장하는 모양). */
        ALL_DAY("2026-09-30T00:00+09:00", "2026-10-01T00:00+09:00", true),
        /** 9/30~10/2 사흘 종일. */
        ALL_DAYS("2026-09-30T00:00+09:00", "2026-10-03T00:00+09:00", true);

        final OffsetDateTime startAt;
        final OffsetDateTime endAt;
        final boolean allDay;

        Target(String startAt, String endAt, boolean allDay) {
            this.startAt = OffsetDateTime.parse(startAt);
            this.endAt = OffsetDateTime.parse(endAt);
            this.allDay = allDay;
        }
    }

    // ---------------------------------------------------------------- 변경 모양

    /** 변경 모양 — 초안의 칸 조합. 말하지 않은 칸은 "안 바뀐다"다. */
    enum Change {
        /** "10월 5일로" */
        DATE(c -> c.date = LocalDate.of(2026, 10, 5)),
        /** "이틀 미뤄" */
        PLUS_2_DAYS(c -> c.dateShiftDays = 2),
        /** "하루 당겨" */
        MINUS_1_DAY(c -> c.dateShiftDays = -1),
        /** "1시로" */
        CLOCK(c -> c.timeOfDay = LocalTime.of(13, 0)),
        /** "30분 뒤로" */
        PLUS_30_MIN(c -> c.timeShiftMinutes = 30),
        /** "1시간 반 당겨" */
        MINUS_90_MIN(c -> c.timeShiftMinutes = -90),
        /** "3시간 뒤로" — 자정을 넘을 수 있다 */
        PLUS_180_MIN(c -> c.timeShiftMinutes = 180),
        /** "10월 5일 3시로"(날짜+시각) */
        START(c -> c.startAt = OffsetDateTime.parse("2026-10-05T15:00+09:00")),
        /** 날짜만 말했는데 모델이 날짜 칸 대신 0시 {@code startAt}으로 낸 모양 */
        START_AT_MIDNIGHT(c -> c.startAt = OffsetDateTime.parse("2026-10-05T00:00+09:00")),
        /** "10월 5일 3시부터 5시 반까지" */
        START_AND_END(c -> {
            c.startAt = OffsetDateTime.parse("2026-10-05T15:00+09:00");
            c.endAt = OffsetDateTime.parse("2026-10-05T17:30+09:00");
        }),
        /** "10월 1일 9시까지로" — 끝만 */
        END(c -> c.endAt = OffsetDateTime.parse("2026-10-01T09:00+09:00")),
        /** 끝만, 그런데 지금 시작보다 앞선다 */
        END_BEFORE_START(c -> c.endAt = OffsetDateTime.parse("2026-09-29T09:00+09:00")),
        /** "종일로 바꿔줘" */
        ALL_DAY_ON(c -> c.allDay = true),
        /** "종일 말고"(시각 없이) */
        ALL_DAY_OFF(c -> c.allDay = false),
        /** "종일 말고 1시로" */
        ALL_DAY_OFF_CLOCK(c -> {
            c.allDay = false;
            c.timeOfDay = LocalTime.of(13, 0);
        }),
        /** 종일을 풀면서 "1시간 뒤로" */
        ALL_DAY_OFF_PLUS_60_MIN(c -> {
            c.allDay = false;
            c.timeShiftMinutes = 60;
        }),
        /** "10월 5일 종일로" */
        ALL_DAY_ON_DATE(c -> {
            c.allDay = true;
            c.date = LocalDate.of(2026, 10, 5);
        }),
        /** 서로 어긋난 두 칸 — 종일이라면서 1시(지시문은 시각이 있으면 allDay:false를 내게 한다) */
        ALL_DAY_ON_CLOCK(c -> {
            c.allDay = true;
            c.timeOfDay = LocalTime.of(13, 0);
        }),
        /** "10월 5일 1시로" */
        DATE_CLOCK(c -> {
            c.date = LocalDate.of(2026, 10, 5);
            c.timeOfDay = LocalTime.of(13, 0);
        }),
        /** "1시부터 3시 반까지" */
        CLOCK_END(c -> {
            c.timeOfDay = LocalTime.of(13, 0);
            c.endAt = OffsetDateTime.parse("2026-09-30T15:30+09:00");
        }),
        /** "모레 1시로" */
        PLUS_2_DAYS_CLOCK(c -> {
            c.dateShiftDays = 2;
            c.timeOfDay = LocalTime.of(13, 0);
        });

        final java.util.function.Consumer<Fields> fill;

        Change(java.util.function.Consumer<Fields> fill) {
            this.fill = fill;
        }

        ScheduleDraft draft() {
            Fields fields = new Fields();
            fill.accept(fields);
            return fields.draft();
        }
    }

    /** 변경 초안의 칸들. */
    static final class Fields {
        OffsetDateTime startAt;
        LocalDate date;
        Integer dateShiftDays;
        LocalTime timeOfDay;
        OffsetDateTime endAt;
        Boolean allDay;
        Integer timeShiftMinutes;
        String newTitle;
        String location;
        UUID categoryId;

        ScheduleDraft draft() {
            return new ScheduleDraft(
                    "회의",
                    startAt,
                    date,
                    dateShiftDays,
                    timeOfDay,
                    endAt,
                    allDay,
                    location,
                    null,
                    categoryId,
                    DraftCategoryKind.PLAIN,
                    DraftRecurrence.NONE,
                    null,
                    null,
                    null,
                    timeShiftMinutes,
                    newTitle,
                    null);
        }
    }

    // ---------------------------------------------------------------- 표

    private static final String SHIFT_REFUSED = "거절 AllDayTimeShiftException";
    private static final String RANGE_REFUSED = "거절 InvalidScheduleTimeRangeException";

    /** 대상 × 변경 → (지금 서버가 저장하는 값, 판정). */
    private static final Map<Target, Map<Change, String[]>> TABLE = Map.of(
            Target.TIMED,
            Map.ofEntries(
                    cell(Change.DATE, "10-05 10:00~10-05 11:00", RULE),
                    cell(Change.PLUS_2_DAYS, "10-02 10:00~10-02 11:00", RULE),
                    cell(Change.MINUS_1_DAY, "09-29 10:00~09-29 11:00", RULE),
                    cell(Change.CLOCK, "09-30 13:00~09-30 14:00", RULE),
                    cell(Change.PLUS_30_MIN, "09-30 10:30~09-30 11:30", RULE),
                    cell(Change.MINUS_90_MIN, "09-30 08:30~09-30 09:30", RULE),
                    cell(Change.PLUS_180_MIN, "09-30 13:00~09-30 14:00", RULE),
                    cell(Change.START, "10-05 15:00~10-05 16:00", RULE),
                    cell(Change.START_AT_MIDNIGHT, "10-05 00:00~10-05 01:00", RULE),
                    cell(Change.START_AND_END, "10-05 15:00~10-05 17:30", RULE),
                    cell(Change.END, "09-30 10:00~10-01 09:00", RULE),
                    cell(Change.END_BEFORE_START, RANGE_REFUSED, UNDECIDED),
                    cell(Change.ALL_DAY_ON, "09-30 00:00~10-01 00:00 종일", RULE),
                    cell(Change.ALL_DAY_OFF, "09-30 10:00~09-30 11:00", RULE),
                    cell(Change.ALL_DAY_OFF_CLOCK, "09-30 13:00~09-30 14:00", RULE),
                    cell(Change.ALL_DAY_OFF_PLUS_60_MIN, "09-30 11:00~09-30 12:00", RULE),
                    cell(Change.ALL_DAY_ON_DATE, "10-05 00:00~10-06 00:00 종일", RULE),
                    cell(Change.ALL_DAY_ON_CLOCK, "09-30 00:00~10-01 00:00 종일", UNDECIDED),
                    cell(Change.DATE_CLOCK, "10-05 13:00~10-05 14:00", RULE),
                    cell(Change.CLOCK_END, "09-30 13:00~09-30 15:30", RULE),
                    cell(Change.PLUS_2_DAYS_CLOCK, "10-02 13:00~10-02 14:00", RULE)),
            Target.OVERNIGHT,
            Map.ofEntries(
                    cell(Change.DATE, "10-05 22:00~10-06 01:00", RULE),
                    cell(Change.PLUS_2_DAYS, "10-02 22:00~10-03 01:00", RULE),
                    cell(Change.MINUS_1_DAY, "09-29 22:00~09-30 01:00", RULE),
                    cell(Change.CLOCK, "09-30 13:00~09-30 16:00", RULE),
                    cell(Change.PLUS_30_MIN, "09-30 22:30~10-01 01:30", RULE),
                    cell(Change.MINUS_90_MIN, "09-30 20:30~09-30 23:30", RULE),
                    cell(Change.PLUS_180_MIN, "10-01 01:00~10-01 04:00", RULE),
                    cell(Change.START, "10-05 15:00~10-05 18:00", RULE),
                    cell(Change.START_AT_MIDNIGHT, "10-05 00:00~10-05 03:00", RULE),
                    cell(Change.START_AND_END, "10-05 15:00~10-05 17:30", RULE),
                    cell(Change.END, "09-30 22:00~10-01 09:00", RULE),
                    cell(Change.END_BEFORE_START, RANGE_REFUSED, UNDECIDED),
                    // 시작한 날 하루 — 자정 뒤 한 시간(10/1)은 빠진다. "그날 하루" 규칙이 자정을 넘는 일정을 따로 말하지 않는다.
                    cell(Change.ALL_DAY_ON, "09-30 00:00~10-01 00:00 종일", UNDECIDED),
                    cell(Change.ALL_DAY_OFF, "09-30 22:00~10-01 01:00", RULE),
                    cell(Change.ALL_DAY_OFF_CLOCK, "09-30 13:00~09-30 16:00", RULE),
                    cell(Change.ALL_DAY_OFF_PLUS_60_MIN, "09-30 23:00~10-01 02:00", RULE),
                    cell(Change.ALL_DAY_ON_DATE, "10-05 00:00~10-06 00:00 종일", RULE),
                    cell(Change.ALL_DAY_ON_CLOCK, "09-30 00:00~10-01 00:00 종일", UNDECIDED),
                    cell(Change.DATE_CLOCK, "10-05 13:00~10-05 16:00", RULE),
                    cell(Change.CLOCK_END, "09-30 13:00~09-30 15:30", RULE),
                    cell(Change.PLUS_2_DAYS_CLOCK, "10-02 13:00~10-02 16:00", RULE)),
            Target.MULTI_DAY,
            Map.ofEntries(
                    cell(Change.DATE, "10-05 10:00~10-07 18:00", RULE),
                    cell(Change.PLUS_2_DAYS, "10-02 10:00~10-04 18:00", RULE),
                    cell(Change.MINUS_1_DAY, "09-29 10:00~10-01 18:00", RULE),
                    // 시작 시각만 1시로, 길이(56시간)를 지켜 끝도 세 시간 밀린다. 여러 날 일정의 "1시로"가 시작만인지 규칙이 없다.
                    cell(Change.CLOCK, "09-30 13:00~10-02 21:00", UNDECIDED),
                    cell(Change.PLUS_30_MIN, "09-30 10:30~10-02 18:30", RULE),
                    cell(Change.MINUS_90_MIN, "09-30 08:30~10-02 16:30", RULE),
                    cell(Change.PLUS_180_MIN, "09-30 13:00~10-02 21:00", RULE),
                    cell(Change.START, "10-05 15:00~10-07 23:00", RULE),
                    cell(Change.START_AT_MIDNIGHT, "10-05 00:00~10-07 08:00", RULE),
                    cell(Change.START_AND_END, "10-05 15:00~10-05 17:30", RULE),
                    cell(Change.END, "09-30 10:00~10-01 09:00", RULE),
                    cell(Change.END_BEFORE_START, RANGE_REFUSED, UNDECIDED),
                    // 사흘에 걸친 일정이 시작한 날 하루 종일로 줄어든다. 여러 날 종일(9/30~10/2)이 되어야 하는지 규칙이 없다.
                    cell(Change.ALL_DAY_ON, "09-30 00:00~10-01 00:00 종일", UNDECIDED),
                    cell(Change.ALL_DAY_OFF, "09-30 10:00~10-02 18:00", RULE),
                    cell(Change.ALL_DAY_OFF_CLOCK, "09-30 13:00~10-02 21:00", UNDECIDED),
                    cell(Change.ALL_DAY_OFF_PLUS_60_MIN, "09-30 11:00~10-02 19:00", RULE),
                    cell(Change.ALL_DAY_ON_DATE, "10-05 00:00~10-06 00:00 종일", UNDECIDED),
                    cell(Change.ALL_DAY_ON_CLOCK, "09-30 00:00~10-01 00:00 종일", UNDECIDED),
                    cell(Change.DATE_CLOCK, "10-05 13:00~10-07 21:00", UNDECIDED),
                    cell(Change.CLOCK_END, "09-30 13:00~09-30 15:30", RULE),
                    cell(Change.PLUS_2_DAYS_CLOCK, "10-02 13:00~10-04 21:00", UNDECIDED)),
            Target.ALL_DAY,
            Map.ofEntries(
                    cell(Change.DATE, "10-05 00:00~10-06 00:00 종일", RULE),
                    cell(Change.PLUS_2_DAYS, "10-02 00:00~10-03 00:00 종일", RULE),
                    cell(Change.MINUS_1_DAY, "09-29 00:00~09-30 00:00 종일", RULE),
                    // 운영 버그(2026-09-29)의 칸. 고치기 전에는 "09-30 13:00~10-01 13:00 종일"이었다.
                    cell(Change.CLOCK, "09-30 13:00~09-30 14:00", RULE),
                    cell(Change.PLUS_30_MIN, SHIFT_REFUSED, RULE),
                    cell(Change.MINUS_90_MIN, SHIFT_REFUSED, RULE),
                    cell(Change.PLUS_180_MIN, SHIFT_REFUSED, RULE),
                    cell(Change.START, "10-05 15:00~10-05 16:00", RULE),
                    // 0시 startAt도 "시각을 말했다"로 읽혀 종일이 풀리고 0시~1시가 된다. 모델이 날짜를 startAt으로 내면 이렇게 된다.
                    cell(Change.START_AT_MIDNIGHT, "10-05 00:00~10-05 01:00", UNDECIDED),
                    cell(Change.START_AND_END, "10-05 15:00~10-05 17:30", RULE),
                    // 종일인 채 끝만 오전 9시 — 종일의 끝이 0시가 아니다. 종일 일정의 끝을 바꾸는 규칙이 없다.
                    cell(Change.END, "09-30 00:00~10-01 09:00 종일", UNDECIDED),
                    cell(Change.END_BEFORE_START, RANGE_REFUSED, UNDECIDED),
                    cell(Change.ALL_DAY_ON, "09-30 00:00~10-01 00:00 종일", RULE),
                    // 시각 없이 종일만 풀면 0시~1시. "시각이 생기면 한 시간"을 0시에 적용한 값이다.
                    cell(Change.ALL_DAY_OFF, "09-30 00:00~09-30 01:00", UNDECIDED),
                    cell(Change.ALL_DAY_OFF_CLOCK, "09-30 13:00~09-30 14:00", RULE),
                    cell(Change.ALL_DAY_OFF_PLUS_60_MIN, "09-30 01:00~09-30 02:00", RULE),
                    cell(Change.ALL_DAY_ON_DATE, "10-05 00:00~10-06 00:00 종일", RULE),
                    cell(Change.ALL_DAY_ON_CLOCK, "09-30 00:00~10-01 00:00 종일", RULE),
                    cell(Change.DATE_CLOCK, "10-05 13:00~10-05 14:00", RULE),
                    cell(Change.CLOCK_END, "09-30 13:00~09-30 15:30", RULE),
                    cell(Change.PLUS_2_DAYS_CLOCK, "10-02 13:00~10-02 14:00", RULE)),
            Target.ALL_DAYS,
            Map.ofEntries(
                    cell(Change.DATE, "10-05 00:00~10-08 00:00 종일", RULE),
                    cell(Change.PLUS_2_DAYS, "10-02 00:00~10-05 00:00 종일", RULE),
                    cell(Change.MINUS_1_DAY, "09-29 00:00~10-02 00:00 종일", RULE),
                    // 사흘 종일이 첫날 한 시간짜리가 된다. 여러 날 종일에 시각을 말했을 때의 규칙이 없다.
                    cell(Change.CLOCK, "09-30 13:00~09-30 14:00", UNDECIDED),
                    cell(Change.PLUS_30_MIN, SHIFT_REFUSED, RULE),
                    cell(Change.MINUS_90_MIN, SHIFT_REFUSED, RULE),
                    cell(Change.PLUS_180_MIN, SHIFT_REFUSED, RULE),
                    cell(Change.START, "10-05 15:00~10-05 16:00", UNDECIDED),
                    cell(Change.START_AT_MIDNIGHT, "10-05 00:00~10-05 01:00", UNDECIDED),
                    cell(Change.START_AND_END, "10-05 15:00~10-05 17:30", RULE),
                    cell(Change.END, "09-30 00:00~10-01 09:00 종일", UNDECIDED),
                    cell(Change.END_BEFORE_START, RANGE_REFUSED, UNDECIDED),
                    cell(Change.ALL_DAY_ON, "09-30 00:00~10-03 00:00 종일", RULE),
                    cell(Change.ALL_DAY_OFF, "09-30 00:00~09-30 01:00", UNDECIDED),
                    cell(Change.ALL_DAY_OFF_CLOCK, "09-30 13:00~09-30 14:00", UNDECIDED),
                    cell(Change.ALL_DAY_OFF_PLUS_60_MIN, "09-30 01:00~09-30 02:00", UNDECIDED),
                    cell(Change.ALL_DAY_ON_DATE, "10-05 00:00~10-08 00:00 종일", RULE),
                    cell(Change.ALL_DAY_ON_CLOCK, "09-30 00:00~10-03 00:00 종일", RULE),
                    cell(Change.DATE_CLOCK, "10-05 13:00~10-05 14:00", UNDECIDED),
                    cell(Change.CLOCK_END, "09-30 13:00~09-30 15:30", RULE),
                    cell(Change.PLUS_2_DAYS_CLOCK, "10-02 13:00~10-02 14:00", UNDECIDED)));

    static Stream<Arguments> cells() {
        List<Arguments> all = new ArrayList<>();
        for (Target target : Target.values()) {
            for (Change change : Change.values()) {
                String[] expected = TABLE.get(target).get(change);
                all.add(Arguments.of(target, change, expected[0], expected[1]));
            }
        }
        return all.stream();
    }

    /** 표의 모든 칸 — 빠진 칸이 있으면 여기서 NPE로 드러난다. */
    @ParameterizedTest(name = "{0} × {1} → {2} ({3})")
    @MethodSource("cells")
    void everyTargetShapeTimesEveryChangeShape(Target target, Change change, String expected, String verdict) {
        Schedule given = given(target);

        assertThat(applied(given, change.draft())).as(verdict).isEqualTo(expected);
    }

    // ---------------------------------------------------------------- 돕는 것

    private String applied(Schedule target, ScheduleDraft draft) {
        try {
            mutator.update(proposal(draft), target.id());
        } catch (RuntimeException refused) {
            return "거절 " + refused.getClass().getSimpleName();
        }
        return cellOf(schedules.lastSaved(), SEOUL);
    }

    static String cellOf(Schedule saved, ZoneId zone) {
        return span(saved.startAt(), saved.endAt(), saved.allDay(), zone);
    }

    static String span(OffsetDateTime startAt, OffsetDateTime endAt, boolean allDay, ZoneId zone) {
        return CELL.format(startAt.atZoneSameInstant(zone)) + "~" + CELL.format(endAt.atZoneSameInstant(zone))
                + (allDay ? " 종일" : "");
    }

    private static Map.Entry<Change, String[]> cell(Change change, String expected, String verdict) {
        return Map.entry(change, new String[] {expected, verdict});
    }

    private Schedule given(Target target) {
        return schedules.given(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "치과",
                        null,
                        target.startAt,
                        target.endAt,
                        target.allDay,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null)));
    }

    private static ScheduleProposal proposal(ScheduleDraft draft) {
        return ScheduleProposal.pending(
                        USER_ID,
                        null,
                        ProposalType.UPDATE,
                        List.of(),
                        List.of(),
                        null,
                        0.9,
                        false,
                        "바꿔줘",
                        List.of(),
                        draft,
                        InterpretationTrace.unknown())
                .accepted();
    }
}
