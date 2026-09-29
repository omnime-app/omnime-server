package com.jaeychoi.omnime.domain.interpretation.view;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.interpretation.ai.InterpretationEntryPoint;
import com.jaeychoi.omnime.domain.interpretation.job.InMemoryInterpretationJobs;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJob;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationJobNotFoundException;
import com.jaeychoi.omnime.domain.interpretation.job.InterpretationMessage;
import com.jaeychoi.omnime.support.common.CursorPage;

/** "N개 더 보기" — 답의 조건을 다시 적용해 20개씩, "다음 ~ 언제야"는 지금부터 하나. */
class ListViewMatchesTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final UUID USER_ID = UUID.randomUUID();
    /** 2026-09-29 12:00 서울. */
    private static final Instant NOW = Instant.parse("2026-09-29T03:00:00Z");

    private final InMemoryInterpretationJobs jobs = new InMemoryInterpretationJobs();
    private final InMemoryCalendarViews views = new InMemoryCalendarViews();
    private final FixedCalendarViewLookup calendar = new FixedCalendarViewLookup();
    private final ListViewMatches matches =
            new ListViewMatches(jobs, views, calendar, userId -> SEOUL, Clock.fixed(NOW, ZoneOffset.UTC));

    @Test
    void pagesThroughEveryMatchByTwenty() {
        IntStream.range(0, 25)
                .forEach(hour -> calendar.with(entry("회의 " + hour, at(9, 29, 0).plusMinutes(hour))));
        calendar.with(entry("점심", at(9, 29, 12)));
        UUID asked = asked(conditions(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 9, 30), "회의", false));

        CursorPage<CalendarEntry> first = matches.list(USER_ID, asked, null);
        CursorPage<CalendarEntry> second = matches.list(USER_ID, asked, first.nextCursor());

        assertThat(first.content()).hasSize(20);
        assertThat(first.hasNext()).isTrue();
        assertThat(second.content()).hasSize(5).noneMatch(entry -> entry.title().equals("점심"));
        assertThat(second.hasNext()).isFalse();
        assertThat(second.nextCursor()).isNull();
    }

    /** "다음 치과 언제야"는 지금부터 처음 맞는 하나다 — 오늘 아침에 이미 끝난 치과가 걸리지 않는다. */
    @Test
    void answersTheNextMatchFromNow() {
        calendar.with(entry("치과", at(9, 29, 9)));
        calendar.with(entry("치과", at(10, 6, 15)));
        calendar.with(entry("치과", at(10, 20, 15)));
        UUID asked = asked(conditions(LocalDate.of(2026, 9, 29), LocalDate.of(2027, 9, 30), "치과", true));

        assertThat(matches.list(USER_ID, asked, null).content())
                .singleElement()
                .satisfies(entry -> assertThat(entry.startAt()).isEqualTo(at(10, 6, 15)));
    }

    @Test
    void refusesAnotherUsersRequestOrOneWithoutAView() {
        UUID asked = asked(conditions(LocalDate.of(2026, 9, 29), LocalDate.of(2026, 9, 30), null, false));
        UUID plain = jobs.save(typed()).id();

        assertThatThrownBy(() -> matches.list(UUID.randomUUID(), asked, null))
                .isInstanceOf(InterpretationJobNotFoundException.class);
        assertThatThrownBy(() -> matches.list(USER_ID, plain, null))
                .isInstanceOf(InterpretationJobNotFoundException.class);
        assertThatThrownBy(() -> matches.list(USER_ID, asked, "%%%"))
                .isInstanceOf(InvalidViewMatchCursorException.class);
    }

    private UUID asked(ViewConditions conditions) {
        UUID id = jobs.save(typed()).id();
        views.save(id, new CalendarViewAnswer(conditions, 0, List.of()));
        return id;
    }

    private static InterpretationJob typed() {
        return InterpretationJob.userSubmitted(
                USER_ID,
                InterpretationEntryPoint.DIRECT,
                new InterpretationMessage(null, "일정 뭐 있어?", List.of(), List.of(), NOW, null),
                false,
                false);
    }

    private static ViewConditions conditions(LocalDate from, LocalDate to, String query, boolean next) {
        return new ViewConditions(from, to, null, query, null, next);
    }

    private static CalendarEntry entry(String title, OffsetDateTime startAt) {
        return new CalendarEntry(
                UUID.randomUUID(), null, title, startAt, startAt.plusHours(1), false, null, false, false);
    }

    private static OffsetDateTime at(int month, int day, int hour) {
        return OffsetDateTime.of(2026, month, day, hour, 0, 0, 0, ZoneOffset.ofHours(9));
    }
}
