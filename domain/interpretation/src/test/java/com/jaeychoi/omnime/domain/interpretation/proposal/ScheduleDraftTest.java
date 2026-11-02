package com.jaeychoi.omnime.domain.interpretation.proposal;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 초안이 모순된 값을 그대로 들고 있지 않게 하는 규칙들. 모델이 잘못 읽은 값 하나가 확정 일정에서
 * 예외가 되거나 달력에서 이상하게 그려지는 것을 여기서 막는다.
 */
class ScheduleDraftTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00+09:00");

    /**
     * 반복과 기간은 지시문이 가르는 두 모양이고 한 건이 동시에 가질 수 없다. WEEKLY인데 종료가 사흘
     * 뒤면 회차가 겹쳐 달력에 계속 켜져 있는 막대가 된다 — 둘 중 하나를 잘못 읽은 것이다.
     */
    @Test
    void dropsTheRecurrenceWhenTheEventAlsoSpansSeveralDays() {
        ScheduleDraft draft = draft(DraftRecurrence.WEEKLY, START_AT.plusDays(3), START_AT.plusMonths(6));

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.NONE);
        assertThat(draft.recurrenceEndAt()).as("반복이 사라지면 반복 종료도 남을 자리가 없다").isNull();
    }

    /** 버리는 쪽은 반복이다. 시작·종료는 입력에 적혀 있어 사용자가 눈으로 확인할 수 있는 사실이다. */
    @Test
    void keepsTheConcreteTimesItWasGiven() {
        ScheduleDraft draft = draft(DraftRecurrence.MONTHLY, START_AT.plusDays(2), null);

        assertThat(draft.startAt()).isEqualTo(START_AT);
        assertThat(draft.endAt()).isEqualTo(START_AT.plusDays(2));
    }

    @Test
    void keepsARepeatThatFitsInsideOneDay() {
        ScheduleDraft draft = draft(DraftRecurrence.WEEKLY, START_AT.plusHours(2), null);

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.WEEKLY);
    }

    /** 종일 일정이 정확히 24시간으로 오는 일이 흔하다. 그것까지 걸면 멀쩡한 "매일 종일"이 망가진다. */
    @Test
    void keepsADailyRepeatThatIsExactlyOneDayLong() {
        ScheduleDraft draft = draft(DraftRecurrence.DAILY, START_AT.plusDays(1), null);

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.DAILY);
    }

    /** 종료 시각이 없으면 기간이 없는 것이다. 반복을 뺏을 근거도 없다. */
    @Test
    void keepsARepeatWithNoEndAt() {
        ScheduleDraft draft = draft(DraftRecurrence.WEEKLY, null, null);

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.WEEKLY);
    }

    /**
     * 날짜만 말한 변경도 제안이 된다. 예전에는 {@code startAt}이 없으면 통째로 버려져서 "10일 뒤로
     * 미뤄줘"류 입력이 전부 빈손으로 끝났다 — 시각은 대상 일정이 알고 있어 초안이 몰라도 된다.
     */
    @Test
    void anUpdateThatOnlyNamesADateIsAProposal() {
        assertThat(moving(null, LocalDate.of(2026, 9, 13)).describesSchedule(ProposalType.UPDATE))
                .isTrue();
    }

    @Test
    void anUpdateThatNamesAClockTimeIsAProposal() {
        assertThat(moving(START_AT, null).describesSchedule(ProposalType.UPDATE))
                .isTrue();
    }

    /** 아무것도 안 바뀌는 변경은 반영해도 아무 일이 일어나지 않는다. 제안이 될 수 없다. */
    @Test
    void anUpdateThatChangesNothingIsNotAProposal() {
        assertThat(moving(null, null).describesSchedule(ProposalType.UPDATE)).isFalse();
    }

    /** 시각이 아니어도 실제로 얹히는 필드 하나면 변경이 성립한다. "회의 3층으로 옮겼어"가 그렇다. */
    @Test
    void anUpdateThatOnlyMovesTheRoomIsAProposal() {
        ScheduleDraft draft = new ScheduleDraft(
                "회의", null, null, null, null, null, null, "3층 회의실", null, null, null, null, null, null, null);

        assertThat(draft.describesSchedule(ProposalType.UPDATE)).isTrue();
    }

    /** 취소에는 새 시각이 있을 자리가 없다. 대상을 가리킬 이름만 있으면 된다. */
    @Test
    void aCancelNeedsNoNewTime() {
        assertThat(moving(null, null).describesSchedule(ProposalType.CANCEL)).isTrue();
    }

    /** 생성은 그대로다. 만들 일정의 시작을 모르면 만들 수 없다. */
    @Test
    void aCreateStillNeedsAStartAt() {
        assertThat(moving(null, LocalDate.of(2026, 9, 13)).describesSchedule(ProposalType.CREATE))
                .isFalse();
        assertThat(moving(START_AT, null).describesSchedule(ProposalType.CREATE))
                .isTrue();
    }

    /** 생성은 만들 일정의 이름이 있어야 한다. 없으면 무엇을 만들지가 없다. */
    @Test
    void aCreateNeedsATitle() {
        ScheduleDraft draft = new ScheduleDraft(
                "  ", START_AT, null, null, null, null, null, null, null, null, null, null, null, null, null);

        assertThat(draft.describesSchedule(ProposalType.CREATE)).isFalse();
    }

    /**
     * <b>변경·취소는 제목을 요구하지 않는다.</b> 대상을 가리키는 일은 {@code ScheduleReference}가 하고,
     * "내일 일정 전부 미뤄줘"에는 댈 이름이 없다. 이름을 요구하면 그런 요청이 통째로 버려진다 —
     * 실제로 {@code NO_SCHEDULE}로 끝난 입력이 있었다.
     */
    @Test
    void anUnnamedUpdateOrCancelStillCounts() {
        ScheduleDraft moveOnly = new ScheduleDraft(
                null, null, null, 1, null, null, null, null, null, null, null, null, null, null, null);

        assertThat(moveOnly.describesSchedule(ProposalType.UPDATE)).isTrue();
        assertThat(moveOnly.describesSchedule(ProposalType.CANCEL)).isTrue();
    }

    private static ScheduleDraft moving(OffsetDateTime startAt, LocalDate newDate) {
        return new ScheduleDraft(
                "회의", startAt, newDate, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    /**
     * 모델은 성격을 낱말("생일")에서 읽고 주기는 규칙에서 세는데, 성격만 맞히고 주기를 빠뜨리는 일이
     * 잦다. 그때는 성격을 믿는다 — 기념일은 해마다 오는 것이라 주기가 곧 성격이다.
     */
    @Test
    void anAnniversaryAlwaysRepeatsYearly() {
        ScheduleDraft draft = kind(DraftCategoryKind.ANNIVERSARY, DraftRecurrence.NONE, null, null);

        assertThat(draft.recurrence()).isEqualTo(DraftRecurrence.YEARLY);
    }

    /** 1=월..7=일. 범위 밖의 수와 겹친 값은 확정 일정까지 가면 회차를 세는 쪽에서 깨진다. */
    @Test
    void keepsOnlyWeekdaysThatExist() {
        ScheduleDraft draft = kind(DraftCategoryKind.PLAIN, DraftRecurrence.WEEKLY, List.of(3, 0, 1, 8, 3, 7), null);

        assertThat(draft.recurrenceWeekdays()).containsExactly(1, 3, 7);
    }

    /** 요일 목록을 받는 주기는 매주뿐이다. 확정 일정이 같은 규칙을 두므로 초안도 같게 둔다. */
    @Test
    void onlyAWeeklyRepeatCarriesWeekdays() {
        ScheduleDraft draft = kind(DraftCategoryKind.PLAIN, DraftRecurrence.MONTHLY, List.of(1, 3), null);

        assertThat(draft.recurrenceWeekdays()).isEmpty();
    }

    /** 처음 있었던 해는 해마다 오는 것에만 있다. */
    @Test
    void onlyAYearlyRepeatCarriesTheFirstYear() {
        ScheduleDraft draft = kind(DraftCategoryKind.PLAIN, DraftRecurrence.WEEKLY, null, 2019);

        assertThat(draft.anniversarySinceYear()).isNull();
    }

    /**
     * 처음 있었던 해는 앞으로 올 수 없다. 모델이 지어냈거나 사용자가 잘못 적은 값인데, 그대로 두면
     * 몇 번째 기념일인지가 음수가 된다.
     */
    @Test
    void dropsAFirstYearThatHasNotHappenedYet() {
        ScheduleDraft draft = kind(DraftCategoryKind.ANNIVERSARY, DraftRecurrence.YEARLY, null, 2030);

        assertThat(draft.anniversarySinceYear()).isNull();
    }

    @Test
    void keepsAFirstYearThatAlreadyHappened() {
        ScheduleDraft draft = kind(DraftCategoryKind.ANNIVERSARY, DraftRecurrence.YEARLY, null, 2019);

        assertThat(draft.anniversarySinceYear()).isEqualTo(2019);
    }

    /** 모델이 다섯 낱말 밖의 무언가를 말해도 해석 전체를 버리지 않는다. 추천이 빗나갈 뿐이다. */
    @Test
    void anUnknownKindReadsAsPlain() {
        assertThat(DraftCategoryKind.of("HABIT")).isEqualTo(DraftCategoryKind.PLAIN);
        assertThat(DraftCategoryKind.of(null)).isEqualTo(DraftCategoryKind.PLAIN);
        assertThat(DraftCategoryKind.of(" challenge ")).isEqualTo(DraftCategoryKind.CHALLENGE);
    }

    /** 2026-08-31(월) 10:00 KST. 아래 반복들은 이 시각에 받았다. */
    private static final OffsetDateTime MONDAY_TEN = OffsetDateTime.parse("2026-08-31T10:00:00+09:00");

    /** "매주 월수 아침 7시"를 월요일 10시에 받으면 오늘 7시는 지났다. 첫 회차는 수요일 7시다. */
    @Test
    void movesAWeeklyFirstOccurrenceThatAlreadyPassedToTheNextRepeatDay() {
        ScheduleDraft draft = repeating(
                DraftRecurrence.WEEKLY, List.of(1, 3), "2026-08-31T07:00:00+09:00", "2026-08-31T08:00:00+09:00", null);

        ScheduleDraft moved = draft.startingNoEarlierThan(MONDAY_TEN);

        assertThat(moved.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-02T07:00:00+09:00"));
        assertThat(moved.endAt()).as("길이는 그대로").isEqualTo(OffsetDateTime.parse("2026-09-02T08:00:00+09:00"));
    }

    /** 요일을 말하지 않은 매주는 시작 요일이 곧 반복 요일이다. 한 주 뒤로 간다. */
    @Test
    void movesAWeeklyRepeatWithoutWeekdaysByAWeek() {
        ScheduleDraft draft = repeating(DraftRecurrence.WEEKLY, null, "2026-08-31T07:00:00+09:00", null, null);

        assertThat(draft.startingNoEarlierThan(MONDAY_TEN).startAt())
                .isEqualTo(OffsetDateTime.parse("2026-09-07T07:00:00+09:00"));
    }

    @Test
    void movesADailyRepeatThatAlreadyPassedToTomorrow() {
        ScheduleDraft draft = repeating(DraftRecurrence.DAILY, null, "2026-08-31T07:00:00+09:00", null, null);

        assertThat(draft.startingNoEarlierThan(MONDAY_TEN).startAt())
                .isEqualTo(OffsetDateTime.parse("2026-09-01T07:00:00+09:00"));
    }

    /** "오늘부터 매일"의 오늘은 지난 것이 아니다. 0시에 시작하는 것은 날짜만 준 것으로 잰다. */
    @Test
    void keepsTodayForARepeatThatGaveOnlyADate() {
        ScheduleDraft draft = repeating(DraftRecurrence.DAILY, null, "2026-08-31T00:00:00+09:00", null, null);

        assertThat(draft.startingNoEarlierThan(MONDAY_TEN)).isSameAs(draft);
    }

    @Test
    void keepsAFirstOccurrenceThatIsStillAhead() {
        ScheduleDraft draft = repeating(DraftRecurrence.WEEKLY, List.of(1, 3), "2026-08-31T16:00:00+09:00", null, null);

        assertThat(draft.startingNoEarlierThan(MONDAY_TEN)).isSameAs(draft);
    }

    /** 매달·매해는 날짜가 곧 뜻이다("매달 25일", "생일"). 옮기면 다른 날이 된다. */
    @Test
    void leavesMonthlyAndYearlyRepeatsAlone() {
        ScheduleDraft monthly = repeating(DraftRecurrence.MONTHLY, null, "2026-08-25T09:00:00+09:00", null, null);

        assertThat(monthly.startingNoEarlierThan(MONDAY_TEN)).isSameAs(monthly);
    }

    /** 반복 종료보다 첫 회차가 늦어지면 종료는 못 쓰는 값이 된다 — 초안이 늘 하던 대로 버린다. */
    @Test
    void dropsARepeatEndThatTheMoveLeftBehind() {
        ScheduleDraft draft = repeating(
                DraftRecurrence.WEEKLY, List.of(1), "2026-08-31T07:00:00+09:00", null, "2026-09-01T00:00:00+09:00");

        assertThat(draft.startingNoEarlierThan(MONDAY_TEN).recurrenceEndAt()).isNull();
    }

    /** 모델이 종일 여정의 끝을 시작과 같게 적었다(0일짜리). 종일의 끝은 이튿날 0시다. */
    @Test
    void endsAnAllDayEventTheNextDayWhenItsEndDidNotComeAfterItsStart() {
        ScheduleDraft draft = allDay("2026-10-03T00:00:00+09:00", "2026-10-03T00:00:00+09:00");

        assertThat(draft.endingAfterStartWhenAllDay().endAt())
                .isEqualTo(OffsetDateTime.parse("2026-10-04T00:00:00+09:00"));
    }

    @Test
    void keepsAnAllDayEndThatAlreadyComesAfterItsStart() {
        ScheduleDraft draft = allDay("2026-10-15T00:00:00+09:00", "2026-10-17T00:00:00+09:00");

        assertThat(draft.endingAfterStartWhenAllDay()).isSameAs(draft);
    }

    private static ScheduleDraft repeating(
            DraftRecurrence recurrence, List<Integer> weekdays, String startAt, String endAt, String recurrenceEndAt) {
        return new ScheduleDraft(
                "수영",
                OffsetDateTime.parse(startAt),
                null,
                null,
                null,
                endAt == null ? null : OffsetDateTime.parse(endAt),
                false,
                null,
                null,
                null,
                null,
                recurrence,
                weekdays,
                recurrenceEndAt == null ? null : OffsetDateTime.parse(recurrenceEndAt),
                null);
    }

    private static ScheduleDraft allDay(String startAt, String endAt) {
        return new ScheduleDraft(
                "강릉",
                OffsetDateTime.parse(startAt),
                null,
                null,
                null,
                OffsetDateTime.parse(endAt),
                true,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);
    }

    private static ScheduleDraft kind(
            DraftCategoryKind kind, DraftRecurrence recurrence, List<Integer> weekdays, Integer sinceYear) {
        return new ScheduleDraft(
                "생일",
                START_AT,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                kind,
                recurrence,
                weekdays,
                null,
                sinceYear);
    }

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    /**
     * 대기 중인 새 일정을 고쳐 말하면 확정 일정의 변경과 같은 규칙이다 — 시각만 말하면 날짜를, 날짜만 말하면 시각을 지키고, 끝을 말하지
     * 않으면 길이를 지킨다. 날짜·시각은 사용자 시간대에서 읽는다(시작의 오프셋이 UTC여도).
     */
    @Test
    void correctsAPendingCreateWithTheSameRulesAsAScheduleChange() {
        ScheduleDraft dentist = created(
                "치과", OffsetDateTime.parse("2026-09-29T06:00Z"), OffsetDateTime.parse("2026-09-29T07:00Z"), false);

        ScheduleDraft at4 = dentist.correctedBy(change(null, LocalTime.of(16, 0), null, null, null), SEOUL);
        ScheduleDraft friday = dentist.correctedBy(change(LocalDate.of(2026, 10, 2), null, null, null, null), SEOUL);
        ScheduleDraft later = dentist.correctedBy(change(null, null, 30, null, null), SEOUL);

        assertThat(at4.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-29T16:00+09:00"));
        assertThat(at4.endAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-29T17:00+09:00").toInstant());
        assertThat(at4.title()).isEqualTo("치과");
        assertThat(friday.startAt()).isEqualTo(OffsetDateTime.parse("2026-10-02T15:00+09:00"));
        assertThat(friday.endAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-10-02T16:00+09:00").toInstant());
        assertThat(later.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-29T15:30+09:00"));
        assertThat(later.endAt().toInstant())
                .isEqualTo(OffsetDateTime.parse("2026-09-29T16:30+09:00").toInstant());
    }

    /**
     * 종일과 시각 있는 일정 사이를 건너면 길이를 지키지 않는다 — 종일 초안에 시각을 말하면 한 시간짜리가 되고, 시각 있는 초안을 종일로
     * 하면 그날 하루다. 종일 초안의 분 이동은 옮길 시각이 없어 버린다. 새 이름·장소는 덮는다.
     */
    @Test
    void crossesBetweenAllDayAndTimedWithoutKeepingTheLength() {
        ScheduleDraft allDay = created(
                "치과",
                OffsetDateTime.parse("2026-09-29T00:00+09:00"),
                OffsetDateTime.parse("2026-09-30T00:00+09:00"),
                true);
        ScheduleDraft timed = created(
                "회의",
                OffsetDateTime.parse("2026-09-29T15:00+09:00"),
                OffsetDateTime.parse("2026-09-29T16:00+09:00"),
                false);

        ScheduleDraft at3 = allDay.correctedBy(change(null, LocalTime.of(15, 0), null, null, null), SEOUL);
        ScheduleDraft wholeDay = timed.correctedBy(change(null, null, null, true, null), SEOUL);
        ScheduleDraft shifted = allDay.correctedBy(change(null, null, 30, null, "스케일링"), SEOUL);

        assertThat(at3.isAllDay()).isFalse();
        assertThat(at3.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-29T15:00+09:00"));
        assertThat(at3.endAt()).isEqualTo(OffsetDateTime.parse("2026-09-29T16:00+09:00"));
        assertThat(wholeDay.isAllDay()).isTrue();
        assertThat(wholeDay.startAt()).isEqualTo(OffsetDateTime.parse("2026-09-29T00:00+09:00"));
        assertThat(wholeDay.endAt()).isEqualTo(OffsetDateTime.parse("2026-09-30T00:00+09:00"));
        assertThat(shifted.startAt()).isEqualTo(allDay.startAt());
        assertThat(shifted.isAllDay()).isTrue();
        assertThat(shifted.title()).isEqualTo("스케일링");
    }

    /**
     * 종일이라면서 시각도 온 고치기({@code allDay:true}와 "3시")는 종일로 남고 시각을 버린다 — 두면 종일 하루가 3시~다음 날 3시로
     * 이틀에 걸친 종일이 된다. 날짜는 따른다.
     */
    @Test
    void anAllDayCorrectionThatAlsoNamesAClockTimeStaysOnWholeDays() {
        ScheduleDraft allDay = created(
                "치과",
                OffsetDateTime.parse("2026-09-29T00:00+09:00"),
                OffsetDateTime.parse("2026-09-30T00:00+09:00"),
                true);

        ScheduleDraft corrected =
                allDay.correctedBy(change(LocalDate.of(2026, 10, 2), LocalTime.of(15, 0), null, true, null), SEOUL);

        assertThat(corrected.isAllDay()).isTrue();
        assertThat(corrected.startAt()).isEqualTo(OffsetDateTime.parse("2026-10-02T00:00+09:00"));
        assertThat(corrected.endAt()).isEqualTo(OffsetDateTime.parse("2026-10-03T00:00+09:00"));
    }

    /**
     * 음력 카드를 고쳐 말해도 음력 날은 따라온다 — 새 음력 날을 말했으면 그것이고, 아니면 그대로다(날이 옮겨졌으면 음력 달 자료를 든 쪽이 새 날에
     * 맞춘다, {@link DraftLunar.Fit}). 음력 날로 옮기는 변경은 자동으로 반영하지 않는다.
     */
    @Test
    void aCorrectionCarriesTheLunarDate() {
        DraftLunar nineTwenty = new DraftLunar("KOREAN", 9, 20, false);
        DraftLunar nineTwentyOne = new DraftLunar("KOREAN", 9, 21, false);
        ScheduleDraft birthday = created(
                        "엄마 생신",
                        OffsetDateTime.parse("2027-10-19T00:00+09:00"),
                        OffsetDateTime.parse("2027-10-20T00:00+09:00"),
                        true)
                .withLunar(nineTwenty);

        ScheduleDraft renamed = birthday.correctedBy(change(null, null, null, null, "어머니 생신"), SEOUL);
        ScheduleDraft lunarDay = birthday.correctedBy(
                change(LocalDate.of(2027, 10, 20), null, null, null, null).withLunar(nineTwentyOne), SEOUL);

        assertThat(renamed.lunar()).isEqualTo(nineTwenty);
        assertThat(lunarDay.lunar()).isEqualTo(nineTwentyOne);
        assertThat(lunarDay.startAt().toLocalDate()).isEqualTo(LocalDate.of(2027, 10, 20));
        assertThat(change(LocalDate.of(2027, 10, 20), null, null, null, null)
                        .withLunar(nineTwentyOne)
                        .usesNewChangeFields())
                .isTrue();
        assertThat(birthday.withLunar(new DraftLunar("KOREAN", 13, 1, false)).lunar())
                .isNull();
    }

    private static ScheduleDraft created(String title, OffsetDateTime start, OffsetDateTime end, boolean allDay) {
        return new ScheduleDraft(
                title,
                start,
                null,
                null,
                null,
                end,
                allDay,
                null,
                null,
                null,
                DraftCategoryKind.PLAIN,
                DraftRecurrence.NONE,
                null,
                null,
                null);
    }

    /** 변경 초안 — 날짜·시각·분 이동·종일·새 이름. */
    private static ScheduleDraft change(
            LocalDate date, LocalTime timeOfDay, Integer shiftMinutes, Boolean allDay, String newTitle) {
        return new ScheduleDraft(
                null,
                null,
                date,
                null,
                timeOfDay,
                null,
                allDay,
                null,
                null,
                null,
                DraftCategoryKind.PLAIN,
                DraftRecurrence.NONE,
                null,
                null,
                null,
                shiftMinutes,
                newTitle,
                null);
    }

    private static ScheduleDraft draft(
            DraftRecurrence recurrence, OffsetDateTime endAt, OffsetDateTime recurrenceEndAt) {
        return new ScheduleDraft(
                "워크샵",
                START_AT,
                null,
                null,
                null,
                endAt,
                null,
                null,
                null,
                null,
                null,
                recurrence,
                null,
                recurrenceEndAt,
                null);
    }

    /** 날을 대지 않은 코스는 여정의 첫 날 — 시작을 사용자 시간대에서 읽은 날 — 에 시각 없이 선다(D9). 날을 댄 줄은 그대로다. */
    @Test
    void undatedStopsGoToTheFirstDayInTheUsersZone() {
        ScheduleDraft trip = itinerary(
                        OffsetDateTime.parse("2026-10-02T15:00:00Z"),
                        new DraftCourseStop(null, LocalTime.of(10, 0), "안목 카페", "안목"),
                        new DraftCourseStop(LocalDate.of(2026, 10, 4), null, "초당 순두부", null))
                .withUndatedStopsOnFirstDay(ZoneId.of("Asia/Seoul"));

        assertThat(trip.course().stops())
                .containsExactly(
                        new DraftCourseStop(LocalDate.of(2026, 10, 3), null, "안목 카페", "안목"),
                        new DraftCourseStop(LocalDate.of(2026, 10, 4), null, "초당 순두부", null));
    }

    /** 코스는 여정에만 있다. 여정은 되풀이하지 않는다. */
    @Test
    void onlyAnItineraryCarriesACourseAndItNeverRepeats() {
        DraftCourse course = new DraftCourse(List.of(new DraftCourseStop(null, null, "안목 카페", null)), true);
        ScheduleDraft plain = new ScheduleDraft(
                "강릉",
                START_AT,
                null,
                null,
                null,
                null,
                true,
                null,
                null,
                null,
                DraftCategoryKind.PLAIN,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                course);
        ScheduleDraft trip = new ScheduleDraft(
                "강릉",
                START_AT,
                null,
                null,
                null,
                null,
                true,
                null,
                null,
                null,
                DraftCategoryKind.ITINERARY,
                DraftRecurrence.WEEKLY,
                null,
                null,
                null,
                null,
                null,
                null,
                course);

        assertThat(plain.course()).isEqualTo(DraftCourse.none());
        assertThat(trip.course().truncated()).isTrue();
        assertThat(trip.recurrence()).isEqualTo(DraftRecurrence.NONE);
    }

    /** 대화에서 날을 고쳐 말해도 코스는 그대로 옮긴다 — 기간 밖이 된 줄도 버리지 않는다. */
    @Test
    void aCorrectionKeepsTheCourse() {
        ScheduleDraft trip = itinerary(
                OffsetDateTime.parse("2026-10-03T00:00:00+09:00"),
                new DraftCourseStop(LocalDate.of(2026, 10, 3), LocalTime.of(10, 0), "안목 카페", "안목"));
        ScheduleDraft moved = new ScheduleDraft(
                null,
                null,
                LocalDate.of(2026, 10, 10),
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null);

        ScheduleDraft corrected = trip.correctedBy(moved, ZoneId.of("Asia/Seoul"));

        assertThat(corrected.startAt()).isEqualTo(OffsetDateTime.parse("2026-10-10T00:00:00+09:00"));
        assertThat(corrected.course()).isEqualTo(trip.course());
    }

    private static ScheduleDraft itinerary(OffsetDateTime startAt, DraftCourseStop... stops) {
        return new ScheduleDraft(
                "강릉",
                startAt,
                null,
                null,
                null,
                startAt.plusDays(2),
                true,
                null,
                null,
                null,
                DraftCategoryKind.ITINERARY,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                new DraftCourse(List.of(stops), false));
    }
}
