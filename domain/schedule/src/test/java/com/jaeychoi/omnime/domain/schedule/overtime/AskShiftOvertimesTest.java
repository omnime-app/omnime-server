package com.jaeychoi.omnime.domain.schedule.overtime;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.ShiftOvertime;
import com.jaeychoi.omnime.domain.schedule.team.ShiftBadge;

/**
 * 근무 종료 알림 — 끝난 근무마다 한 번, 같은 근무는 다시 돌아도 묻지 않는다, 답한 근무는 묻지 않는다, 한 근무의 실패가 다른 근무를 막지 않는다.
 * 어떤 근무가 끝났는지 고르는 규칙은 SQL이라 영속성 시험이 지킨다.
 */
class AskShiftOvertimesTest {

    private static final Instant NOW = Instant.parse("2026-11-03T06:01:00Z");
    private static final UUID ME = UUID.randomUUID();

    private final InMemoryShiftOvertimeAsks asks = new InMemoryShiftOvertimeAsks();
    private final List<ShiftOvertimeAsk> sent = new ArrayList<>();
    private final ShiftOvertimeEvents events = new ShiftOvertimeEvents() {
        @Override
        public void asked(ShiftOvertimeAsk ask) {
            sent.add(ask);
        }

        @Override
        public void dropped(DroppedShiftOvertime dropped) {}
    };

    private AskShiftOvertimes asking(com.jaeychoi.omnime.domain.schedule.team.ScheduleShifts shifts) {
        return new AskShiftOvertimes(asks, shifts, events, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(30));
    }

    @Test
    void asksEachEndedShiftOnceEvenWhenTheWorkerRunsAgain() {
        UUID day = UUID.randomUUID();
        asks.ended(new ShiftEnded(day, ME, "데이", false, null));
        AskShiftOvertimes asking = asking((viewer, ids) -> Map.of());

        assertThat(asking.askDue(10)).isEqualTo(1);
        assertThat(asking.askDue(10)).isZero();

        assertThat(sent).singleElement().satisfies(ask -> {
            assertThat(ask.scheduleId()).isEqualTo(day);
            assertThat(ask.userId()).isEqualTo(ME);
            assertThat(ask.shiftName()).isEqualTo("데이");
            assertThat(ask.hasPlan()).isFalse();
        });
        assertThat(asks.rowOf(day, ME).askedAt()).isEqualTo(NOW);
    }

    /** 다른 대가 먼저 줄을 넣었으면(잠금이 풀려 겹친 회차) 이쪽은 보내지 않는다. */
    @Test
    void doesNotSendWhenSomeoneElseClaimedTheShiftFirst() {
        UUID day = UUID.randomUUID();
        ShiftEnded ended = new ShiftEnded(day, ME, "데이", false, null);
        ShiftOvertimeAsks raced = new ShiftOvertimeAsks() {
            @Override
            public List<ShiftEnded> endedBetween(Instant since, Instant now, UUID after, int limit) {
                return after == null ? List.of(ended) : List.of();
            }

            @Override
            public boolean claim(UUID scheduleId, UUID userId, Instant at) {
                return false;
            }

            @Override
            public void answer(UUID scheduleId, UUID userId, ShiftOvertimeAnswer answer, Instant at) {}
        };

        int asked = new AskShiftOvertimes(
                        raced,
                        (viewer, ids) -> Map.of(),
                        events,
                        Clock.fixed(NOW, ZoneOffset.UTC),
                        Duration.ofMinutes(30))
                .askDue(10);

        assertThat(asked).isZero();
        assertThat(sent).isEmpty();
    }

    @Test
    void aShiftAnsweredBeforeTheNoticeIsNotAsked() {
        UUID day = UUID.randomUUID();
        asks.ended(new ShiftEnded(day, ME, "데이", false, null));
        asks.answer(day, ME, ShiftOvertimeAnswer.NONE, NOW.minusSeconds(600));

        assertThat(asking((viewer, ids) -> Map.of()).askDue(10)).isZero();
        assertThat(sent).isEmpty();
    }

    /** 연장 예정은 알림에 실린다 — 문구가 "연장 예정 2시간대로 근무했나요?"가 된다. 모임 근무의 이름은 근무표에서 읽는다. */
    @Test
    void carriesThePlanAndTheTeamShiftName() {
        UUID open = UUID.randomUUID();
        ShiftOvertime planned = new ShiftOvertime(120, ShiftOvertime.Side.AFTER, null);
        asks.ended(new ShiftEnded(open, ME, null, true, planned));

        asking((viewer, ids) ->
                        Map.of(open, new ShiftBadge(UUID.randomUUID(), "12월 근무표", "D", "오픈", "바리스타", null, 60, null)))
                .askDue(10);

        assertThat(sent).singleElement().satisfies(ask -> {
            assertThat(ask.shiftName()).isEqualTo("오픈");
            assertThat(ask.planned()).isEqualTo(planned);
        });
    }

    /** 한 근무에서 보내다 실패해도 다음 근무는 묻는다. 실패한 근무는 줄이 남아 다시 묻지 않는다(재시도 큐 없음). */
    @Test
    void oneFailureDoesNotStopTheOthersAndIsNotRetried() {
        UUID first = new UUID(0, 1);
        UUID second = new UUID(0, 2);
        asks.ended(new ShiftEnded(first, ME, "데이", false, null));
        asks.ended(new ShiftEnded(second, ME, "나이트", false, null));
        List<UUID> delivered = new ArrayList<>();
        ShiftOvertimeEvents flaky = new ShiftOvertimeEvents() {
            @Override
            public void asked(ShiftOvertimeAsk ask) {
                if (ask.scheduleId().equals(first)) {
                    throw new IllegalStateException("gateway down");
                }
                delivered.add(ask.scheduleId());
            }

            @Override
            public void dropped(DroppedShiftOvertime dropped) {}
        };
        AskShiftOvertimes asking = new AskShiftOvertimes(
                asks, (viewer, ids) -> Map.of(), flaky, Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofMinutes(30));

        asking.askDue(1);
        asking.askDue(1);

        assertThat(delivered).containsExactly(second);
        assertThat(asks.rowOf(first, ME)).isNotNull();
    }
}
