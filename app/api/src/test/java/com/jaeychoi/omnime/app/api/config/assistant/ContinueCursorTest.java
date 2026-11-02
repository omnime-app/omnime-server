package com.jaeychoi.omnime.app.api.config.assistant;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jaeychoi.omnime.app.api.config.assistant.ProposeCreateTool.NewSchedule;
import com.jaeychoi.omnime.domain.assistant.tool.TurnContinuation;

/**
 * 사진 이어 찾기의 거르기 기준(2026-11-02) — 묶음 제안 도구가 이어 찾는 턴에서 앞 턴이 만든 데보다 이른 항목을 버리는 규칙. 종일은 그날 0시로 세고,
 * 기준과 같은 시각은 남는다.
 */
class ContinueCursorTest {
    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final ObjectMapper JSON = new ObjectMapper();
    /** 앞 턴이 마지막으로 만든 카드 — 11월 18일 14:00. */
    private static final Instant CURSOR =
            OffsetDateTime.parse("2026-11-18T14:00:00+09:00").toInstant();

    @Test
    void anItemStartingBeforeTheCursorIsDropped() {
        assertThat(dropped(CURSOR, timed("2026-11-18T13:59"))).isTrue();
        assertThat(dropped(CURSOR, timed("2026-11-03T09:00"))).isTrue();
    }

    @Test
    void anItemAtExactlyTheCursorOrLaterIsKept() {
        assertThat(dropped(CURSOR, timed("2026-11-18T14:00"))).isFalse();
        assertThat(dropped(CURSOR, timed("2026-11-18T14:01"))).isFalse();
    }

    /** 확인을 기다리는 카드는 달력에 없어 "같은 날 같은 일정"이 보지 못한다 — 기준 시각에 같은 이름으로 만든 것은 버리고 다른 일정은 남긴다. */
    @Test
    void anItemAtTheCursorThatWasAlreadyMadeIsDroppedButAnotherIsKept() {
        TurnContinuation turn = new TurnContinuation(Optional.of(CURSOR), List.of("수학 학원"));

        assertThat(turn.alreadyMade(CURSOR, "수학학원")).isTrue();
        assertThat(turn.alreadyMade(CURSOR, "영어 학원")).isFalse();
        assertThat(turn.alreadyMade(CURSOR.plusSeconds(60), "수학 학원")).isFalse();
    }

    @Test
    void anAllDayItemCountsAsMidnightOfItsDay() {
        assertThat(dropped(CURSOR, allDay("2026-11-18"))).isTrue();
        assertThat(dropped(CURSOR, allDay("2026-11-19"))).isFalse();

        Instant allDayCursor = allDay("2026-11-18").sortKey().toInstant();
        assertThat(dropped(allDayCursor, allDay("2026-11-18"))).isFalse();
        assertThat(dropped(allDayCursor, timed("2026-11-18T00:00"))).isFalse();
        assertThat(dropped(allDayCursor, timed("2026-11-17T23:59"))).isTrue();
    }

    @Test
    void aTurnThatIsNotAContinuationDropsNothing() {
        assertThat(new TurnContinuation().alreadyMade(Instant.EPOCH, "E2E")).isFalse();
    }

    private static boolean dropped(Instant cursor, NewSchedule draft) {
        return new TurnContinuation(Optional.of(cursor))
                .alreadyMade(draft.sortKey().toInstant(), draft.title());
    }

    @Test
    void theCursorIsTheLatestMadeStartAndOnlyWhenSomethingWasLeft() {
        TurnContinuation turn = new TurnContinuation();
        turn.made(timed("2026-11-10T09:00").sortKey().toInstant());
        turn.made(CURSOR);
        turn.made(timed("2026-11-12T09:00").sortKey().toInstant());

        assertThat(turn.cursor()).isEmpty();

        turn.more();

        assertThat(turn.cursor()).contains(CURSOR);
    }

    @Test
    void moreWithoutAnyCardMadeLeavesNoCursor() {
        TurnContinuation turn = new TurnContinuation(Optional.of(CURSOR));
        turn.more();

        assertThat(turn.cursor()).isEmpty();
        assertThat(turn.after()).contains(CURSOR);
    }

    private static NewSchedule timed(String local) {
        OffsetDateTime start =
                java.time.LocalDateTime.parse(local).atZone(SEOUL).toOffsetDateTime();
        return new NewSchedule(JSON.createObjectNode(), "E2E", start, false, SEOUL);
    }

    private static NewSchedule allDay(String day) {
        OffsetDateTime start =
                java.time.LocalDate.parse(day).atStartOfDay(SEOUL).toOffsetDateTime();
        return new NewSchedule(JSON.createObjectNode(), "E2E", start, true, SEOUL);
    }
}
