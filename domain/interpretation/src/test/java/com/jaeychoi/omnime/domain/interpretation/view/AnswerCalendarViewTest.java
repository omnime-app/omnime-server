package com.jaeychoi.omnime.domain.interpretation.view;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

/**
 * 조건으로 서버가 답을 찾는 규칙 — 기간(오늘 하루·한 주·366일 상한), "다음 ~ 언제", 성격·이름·해냈는지로 거르기, 앞 다섯 줄과 전체 수.
 * 달력 자체(함께하는 일정·반복 펼치기)는 {@code ScheduleCalendarViewLookupTest}가 본다.
 */
class AnswerCalendarViewTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 2026-09-28(월) 12:00 서울. */
    private static final ZonedDateTime NOW = ZonedDateTime.of(2026, 9, 28, 12, 0, 0, 0, SEOUL);

    private final FixedCalendarViewLookup calendar = new FixedCalendarViewLookup();
    private final AnswerCalendarView view = new AnswerCalendarView(calendar);

    @Test
    void searchesOneDayAsAHalfOpenRangeInTheUsersZone() {
        CalendarEntry monday = entry("회의", "2026-10-06T10:00:00+09:00");
        calendar.with(monday).with(entry("다음 날", "2026-10-07T00:00:00+09:00"));

        CalendarViewAnswer answer = view.answer(USER_ID, dates("2026-10-06", "2026-10-07"), NOW);

        assertThat(answer.items()).containsExactly(monday.item());
        assertThat(answer.total()).isEqualTo(1);
        assertThat(calendar.searched()).singleElement().satisfies(range -> {
            assertThat(range[0]).isEqualTo(OffsetDateTime.parse("2026-10-06T00:00:00+09:00"));
            assertThat(range[1]).isEqualTo(OffsetDateTime.parse("2026-10-07T00:00:00+09:00"));
        });
    }

    @Test
    void searchesAWeekInStartOrder() {
        CalendarEntry friday = entry("금요일", "2026-10-02T09:00:00+09:00");
        CalendarEntry tuesday = entry("화요일", "2026-09-29T09:00:00+09:00");
        calendar.with(friday).with(tuesday).with(entry("다음 주", "2026-10-05T09:00:00+09:00"));

        CalendarViewAnswer answer = view.answer(USER_ID, dates("2026-09-28", "2026-10-05"), NOW);

        assertThat(answer.items()).containsExactly(tuesday.item(), friday.item());
    }

    /** 기간을 말하지 않았으면 오늘 하루다. 끝이 시작보다 앞이면 시작한 날 하루다. */
    @Test
    void defaultsToTodayAndToOneDayWhenTheEndIsMissingOrBackwards() {
        CalendarViewAnswer today = view.answer(USER_ID, dates(null, null), NOW);
        CalendarViewAnswer backwards = view.answer(USER_ID, dates("2026-10-06", "2026-10-01"), NOW);

        assertThat(today.conditions().from()).isEqualTo(LocalDate.of(2026, 9, 28));
        assertThat(today.conditions().to()).isEqualTo(LocalDate.of(2026, 9, 29));
        assertThat(backwards.conditions().from()).isEqualTo(LocalDate.of(2026, 10, 6));
        assertThat(backwards.conditions().to()).isEqualTo(LocalDate.of(2026, 10, 7));
    }

    @Test
    void capsTheRangeAt366Days() {
        CalendarViewAnswer answer = view.answer(USER_ID, dates("2026-09-28", "2028-01-01"), NOW);

        assertThat(answer.conditions().to()).isEqualTo(LocalDate.of(2027, 9, 29));
        assertThat(calendar.searched().getFirst()[1]).isEqualTo(OffsetDateTime.parse("2027-09-29T00:00:00+09:00"));
    }

    /** "다음 치과 언제야" — 지금부터 처음 맞는 회차 하나. 지난 것은 들지 않고, 맞은 수는 1이다. */
    @Test
    void findsOnlyTheNextMatchFromNow() {
        calendar.with(entry("치과", "2026-09-20T10:00:00+09:00")).with(entry("회의", "2026-10-01T10:00:00+09:00"));
        CalendarEntry next = entry("치과 정기검진", "2026-10-10T10:00:00+09:00");
        calendar.with(next).with(entry("치과", "2026-11-10T10:00:00+09:00"));

        CalendarViewAnswer answer = view.answer(USER_ID, new ViewConditions(null, null, null, "치과", null, true), NOW);

        assertThat(answer.items()).containsExactly(next.item());
        assertThat(answer.total()).isEqualTo(1);
        assertThat(answer.conditions().next()).isTrue();
        assertThat(answer.conditions().from()).isEqualTo(LocalDate.of(2026, 9, 28));
        assertThat(answer.conditions().to()).isEqualTo(LocalDate.of(2027, 9, 29));
        assertThat(calendar.searched().getFirst()[0]).isEqualTo(NOW.toOffsetDateTime());
    }

    /**
     * "다음 챌린지 언제야" — 오늘 이미 체크한 회차는 다음이 아니다. 내일 회차가 답이다. 체크가 없는 기념일은 오늘 것이 그대로 답이다.
     */
    @Test
    void skipsAnOccurrenceAlreadyDoneWhenAskingForTheNextOne() {
        CalendarEntry doneToday = allDay("물 2L", "2026-09-28", ViewKind.CHALLENGE, true);
        CalendarEntry tomorrow = allDay("물 2L", "2026-09-29", ViewKind.CHALLENGE, false);
        CalendarEntry anniversary = allDay("결혼기념일", "2026-09-28", ViewKind.ANNIVERSARY, false);
        calendar.with(doneToday).with(tomorrow).with(anniversary);

        CalendarViewAnswer challenge = view.answer(
                USER_ID, new ViewConditions(null, null, List.of(ViewKind.CHALLENGE), null, null, true), NOW);
        CalendarViewAnswer next = view.answer(
                USER_ID, new ViewConditions(null, null, List.of(ViewKind.ANNIVERSARY), null, null, true), NOW);

        assertThat(challenge.items()).containsExactly(tomorrow.item());
        assertThat(next.items()).containsExactly(anniversary.item());
    }

    @Test
    void findsNothingNextAsAnAnswerWithTotalZero() {
        CalendarViewAnswer answer = view.answer(USER_ID, new ViewConditions(null, null, null, "치과", null, true), NOW);

        assertThat(answer.total()).isZero();
        assertThat(answer.items()).isEmpty();
    }

    /** 성격은 보는 사람이 보는 종류다. 성격을 말하면 종류 없는 일정은 빠지고, 말하지 않으면 든다. */
    @Test
    void filtersByKindAndKeepsUncategorizedOnlyWithoutKinds() {
        CalendarEntry todo = entry("보고서", "2026-10-06T09:00:00+09:00", ViewKind.TODO, false);
        CalendarEntry trip = entry("강릉", "2026-10-06T00:00:00+09:00", ViewKind.ITINERARY, false);
        CalendarEntry plain = entry("점심", "2026-10-06T12:00:00+09:00", null, false);
        calendar.with(todo).with(trip).with(plain);

        CalendarViewAnswer todos = view.answer(
                USER_ID, new ViewConditions(day(6), day(7), List.of(ViewKind.TODO), null, null, false), NOW);
        CalendarViewAnswer trips = view.answer(
                USER_ID, new ViewConditions(day(6), day(7), List.of(ViewKind.ITINERARY), null, null, false), NOW);
        CalendarViewAnswer all = view.answer(USER_ID, dates("2026-10-06", "2026-10-07"), NOW);

        assertThat(todos.items()).containsExactly(todo.item());
        assertThat(trips.items()).containsExactly(trip.item());
        assertThat(all.total()).isEqualTo(3);
    }

    @Test
    void matchesTheQueryAsACaseInsensitiveSubstringOfTheTitle() {
        CalendarEntry standup = entry("Daily Standup 회의", "2026-10-06T09:00:00+09:00");
        calendar.with(standup).with(entry("점심", "2026-10-06T12:00:00+09:00"));

        CalendarViewAnswer english =
                view.answer(USER_ID, new ViewConditions(day(6), day(7), null, "standup", null, false), NOW);
        CalendarViewAnswer korean =
                view.answer(USER_ID, new ViewConditions(day(6), day(7), null, "회의", null, false), NOW);

        assertThat(english.items()).containsExactly(standup.item());
        assertThat(korean.items()).containsExactly(standup.item());
    }

    /** 남은 것·끝낸 것은 체크가 붙는 성격(할 일·챌린지)에서만 뜻이 있다. 체크가 없는 일정은 빠진다. */
    @Test
    void filtersByStatusOnlyAmongCheckableKinds() {
        CalendarEntry open = entry("보고서", "2026-10-06T09:00:00+09:00", ViewKind.TODO, false);
        CalendarEntry done = entry("운동", "2026-10-06T07:00:00+09:00", ViewKind.CHALLENGE, true);
        calendar.with(open)
                .with(done)
                .with(entry("회의", "2026-10-06T10:00:00+09:00", ViewKind.PLAIN, false))
                .with(entry("생일", "2026-10-06T00:00:00+09:00", ViewKind.ANNIVERSARY, true))
                .with(entry("종류 없음", "2026-10-06T11:00:00+09:00", null, false));

        CalendarViewAnswer remaining =
                view.answer(USER_ID, new ViewConditions(day(6), day(7), null, null, ViewStatus.OPEN, false), NOW);
        CalendarViewAnswer finished =
                view.answer(USER_ID, new ViewConditions(day(6), day(7), null, null, ViewStatus.DONE, false), NOW);

        assertThat(remaining.items()).containsExactly(open.item());
        assertThat(finished.items()).containsExactly(done.item());
    }

    @Test
    void keepsTheFirstFiveAndCountsEveryMatch() {
        List<CalendarEntry> entries = IntStream.range(0, 7)
                .mapToObj(hour -> entry("일정 " + hour, "2026-10-06T%02d:00:00+09:00".formatted(9 + hour)))
                .toList();
        entries.reversed().forEach(calendar::with);

        CalendarViewAnswer answer = view.answer(USER_ID, dates("2026-10-06", "2026-10-07"), NOW);

        assertThat(answer.total()).isEqualTo(7);
        assertThat(answer.items())
                .containsExactlyElementsOf(entries.subList(0, AnswerCalendarView.SHOWN).stream()
                        .map(CalendarEntry::item)
                        .toList());
    }

    private static ViewConditions dates(String from, String to) {
        return new ViewConditions(
                from == null ? null : LocalDate.parse(from),
                to == null ? null : LocalDate.parse(to),
                null,
                null,
                null,
                false);
    }

    private static LocalDate day(int october) {
        return LocalDate.of(2026, 10, october);
    }

    private static CalendarEntry entry(String title, String startAt) {
        return entry(title, startAt, ViewKind.PLAIN, false);
    }

    private static CalendarEntry entry(String title, String startAt, ViewKind kind, boolean completed) {
        OffsetDateTime start = OffsetDateTime.parse(startAt);
        return new CalendarEntry(
                UUID.randomUUID(), null, title, start, start.plusHours(1), false, kind, false, completed);
    }

    /** 하루 종일 회차 — 지금(12시)도 진행 중이라 "지금부터" 찾기에 든다. */
    private static CalendarEntry allDay(String title, String date, ViewKind kind, boolean completed) {
        OffsetDateTime start = OffsetDateTime.parse(date + "T00:00:00+09:00");
        return new CalendarEntry(UUID.randomUUID(), null, title, start, start.plusDays(1), true, kind, true, completed);
    }
}
