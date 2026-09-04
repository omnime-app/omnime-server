package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleCursor;
import com.jaeychoi.omnime.support.common.CursorPage;

/**
 * 커서 페이징이 시각을 자르는 기준.
 *
 * <p>기준 시각(anchor)과 커서의 {@code startAt}은 <b>순간</b>이다. 어느 오프셋으로 적혀 있든 같은
 * 순간이면 같은 자리를 가리켜야 한다 — 그러지 않으면 클라이언트가 커서를 그대로 되돌려주었는데도
 * 페이지 경계에서 항목이 중복되거나 빠진다.
 *
 * <p>{@code from}을 주지 않았을 때의 기준 시각이 UTC로 만들어지는 것({@link ListSchedules})은 하루를
 * UTC로 자르는 것과 다르다. 그 값은 "지금"이라는 <b>순간</b>이고, 순간에는 시간대가 없다.
 */
class ScheduleQueryAnchorTimezoneTest {

    private static final UUID USER_ID = UUID.randomUUID();
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Instant NOW = Instant.parse("2026-09-05T03:00:00Z");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final ListSchedules listSchedules = new ListSchedules(schedules, Clock.fixed(NOW, ZoneOffset.UTC));

    /**
     * 같은 순간을 KST 오프셋으로 준 {@code from}과 UTC 오프셋으로 준 {@code from}이 같은 페이지를
     * 돌려준다. 클라이언트가 시각을 정규화해 보내는지 로컬 오프셋으로 보내는지에 결과가 걸리지 않는다.
     */
    @Test
    void anAnchorGivenInKoreanOffsetSelectsTheSameSchedulesAsTheSameInstantInUtc() {
        Schedule before = save(OffsetDateTime.parse("2026-09-05T11:00:00+09:00"));
        Schedule after = save(OffsetDateTime.parse("2026-09-05T13:00:00+09:00"));

        OffsetDateTime inSeoul = OffsetDateTime.parse("2026-09-05T12:00:00+09:00");
        OffsetDateTime inUtc = inSeoul.withOffsetSameInstant(ZoneOffset.UTC);

        assertThat(ids(listSchedules.list(USER_ID, inSeoul, null, 20)))
                .containsExactly(after.id())
                .doesNotContain(before.id());
        assertThat(ids(listSchedules.list(USER_ID, inUtc, null, 20)))
                .isEqualTo(ids(listSchedules.list(USER_ID, inSeoul, null, 20)));
    }

    /** {@code from}이 없으면 "지금"이 기준이다. 그 값은 UTC로 적히지만 가리키는 것은 순간이다. */
    @Test
    void theDefaultAnchorIsTheCurrentInstantNotTheStartOfSomeUtcDay() {
        Schedule alreadyOver = save(OffsetDateTime.parse("2026-09-05T11:00:00+09:00"));
        Schedule stillAhead = save(OffsetDateTime.parse("2026-09-05T13:00:00+09:00"));

        assertThat(ids(listSchedules.list(USER_ID, null, null, 20)))
                .as("KST 정오(=03:00Z)가 기준이므로 오전 일정은 지나갔다")
                .containsExactly(stillAhead.id())
                .doesNotContain(alreadyOver.id());
    }

    /** 커서는 오프셋을 붙여 싣고 그대로 되읽는다. 문자열로 왕복하면서 오프셋을 잃지 않는다. */
    @Test
    void aCursorKeepsTheOffsetItWasBuiltWith() {
        ScheduleCursor cursor = new ScheduleCursor(
                OffsetDateTime.parse("2026-09-05T00:00:00+09:00"),
                OffsetDateTime.parse("2026-09-05T17:00:00+09:00"),
                UUID.randomUUID());

        ScheduleCursor decoded = ScheduleCursor.decode(cursor.encode());

        assertThat(decoded).isEqualTo(cursor);
        assertThat(decoded.startAt().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
        assertThat(decoded.anchor().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
    }

    /**
     * <b>{@code OffsetDateTime.equals}는 오프셋까지 본다.</b> 같은 순간이라도 오프셋이 다르면 같지
     * 않으므로, 커서를 맞대는 자리에서는 순간으로 비교해야 한다.
     */
    @Test
    void twoCursorsForTheSameInstantDifferInOffsetButNotInInstant() {
        UUID id = UUID.randomUUID();
        OffsetDateTime anchor = OffsetDateTime.parse("2026-09-05T00:00:00+09:00");
        ScheduleCursor inSeoul = new ScheduleCursor(anchor, OffsetDateTime.parse("2026-09-05T17:00:00+09:00"), id);
        ScheduleCursor inUtc = new ScheduleCursor(
                anchor.withOffsetSameInstant(ZoneOffset.UTC),
                OffsetDateTime.parse("2026-09-05T17:00:00+09:00").withOffsetSameInstant(ZoneOffset.UTC),
                id);

        assertThat(ScheduleCursor.decode(inUtc.encode())).isNotEqualTo(ScheduleCursor.decode(inSeoul.encode()));
        assertThat(ScheduleCursor.decode(inUtc.encode()).startAt().toInstant())
                .as("가리키는 순간은 같다 — DB의 timestamptz 비교가 보는 것이 이것이다")
                .isEqualTo(ScheduleCursor.decode(inSeoul.encode()).startAt().toInstant());
    }

    /** 페이지를 끝까지 넘겨도 항목이 중복되거나 빠지지 않는다. 커서에 오프셋이 섞여 있어도 같다. */
    @Test
    void pagingAcrossADayBoundaryVisitsEveryScheduleExactlyOnce() {
        List<Schedule> saved = List.of(
                save(OffsetDateTime.parse("2026-09-05T23:00:00+09:00")),
                save(OffsetDateTime.parse("2026-09-05T23:30:00+09:00")),
                save(OffsetDateTime.parse("2026-09-06T00:30:00+09:00")),
                save(OffsetDateTime.parse("2026-09-06T01:00:00+09:00")));

        CursorPage<Schedule> first = listSchedules.list(USER_ID, null, null, 2);
        CursorPage<Schedule> second = listSchedules.list(USER_ID, null, first.nextCursor(), 2);

        assertThat(first.hasNext()).isTrue();
        assertThat(ids(first)).hasSize(2);
        assertThat(ids(second)).hasSize(2);
        assertThat(java.util.stream.Stream.concat(ids(first).stream(), ids(second).stream())
                        .toList())
                .containsExactlyInAnyOrderElementsOf(
                        saved.stream().map(Schedule::id).toList());
    }

    /** 하루가 25시간인 날의 반복된 한 시간도 정렬에서 뒤섞이지 않는다. 정렬 기준이 순간이라 그렇다. */
    @Test
    void theHourRepeatedByADstFallBackKeepsItsOrder() {
        Schedule firstOneThirty = save(OffsetDateTime.parse("2026-11-01T01:30:00-04:00"));
        Schedule secondOneThirty = save(OffsetDateTime.parse("2026-11-01T01:30:00-05:00"));

        CursorPage<Schedule> page =
                listSchedules.list(USER_ID, OffsetDateTime.parse("2026-11-01T00:00:00-04:00"), null, 20);

        assertThat(ids(page))
                .as("먼저 온 01:30(EDT)이 나중에 온 01:30(EST)보다 앞이다")
                .containsExactly(firstOneThirty.id(), secondOneThirty.id());
    }

    private static List<UUID> ids(CursorPage<Schedule> page) {
        return page.content().stream().map(Schedule::id).toList();
    }

    private Schedule save(OffsetDateTime startAt) {
        return schedules.save(Schedule.create(
                USER_ID,
                new NewSchedule(
                        "제목", null, startAt, startAt.plusHours(1), false, SEOUL.getId(), null, null, List.of())));
    }
}
