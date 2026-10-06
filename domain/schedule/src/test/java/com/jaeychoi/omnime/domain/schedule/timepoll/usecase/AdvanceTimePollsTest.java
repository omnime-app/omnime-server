package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_15;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_16;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.SEOUL;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.evening;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/**
 * 정기 작업(설계 8절) — 마감 시각이 지나면 마감, 첫 후보가 시작하면 닫기, 마감 뒤 정하지 않으면 하루 한 번 "확정해 주세요". 같은 시각에
 * 두 번 돌아도, 지금 마감·마지막 답과 겹쳐도 알림은 한 번이다 — 상태(와 알린 때)를 바꾼 줄만 알린다.
 */
class AdvanceTimePollsTest {

    /** 기본 투표의 마감 — 10월 14일 오후 9시(서울). */
    private static final Instant DEADLINE = Instant.parse("2026-10-14T12:00:00Z");
    /** 기본 투표의 첫 후보 시작 — 10월 15일 오후 6시(서울). */
    private static final Instant FIRST_START =
            OCT_15.atTime(18, 0).atZone(SEOUL).toInstant();

    private final TimePollWorld world = new TimePollWorld();

    @Test
    void closesAtTheDeadlineAndTellsTheCreatorAndTheMissedOnlyOnce() {
        TimePoll poll = world.created();
        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());
        world.events.seen.clear();
        world.clock.set(DEADLINE.minusSeconds(1));
        assertThat(world.advance.closeDue(100)).as("마감 전").isZero();

        world.clock.set(DEADLINE);
        assertThat(world.advance.closeDue(100)).isEqualTo(1);
        assertThat(world.advance.closeDue(100)).as("같은 시각에 두 번 돌아도 한 번").isZero();

        TimePoll closed = world.polls.find(poll.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(TimePollStatus.CLOSED);
        assertThat(closed.closeReason()).isEqualTo(TimePollCloseReason.DEADLINE);
        assertThat(closed.closedAt()).isEqualTo(DEADLINE);
        assertThat(world.events.seen)
                .containsExactlyInAnyOrder("deadlinePassed " + poll.id(), "missed " + LEADER, "missed " + BEN);
    }

    @Test
    void sendsNothingWhenTheLastAnswerOrCloseNowGotThereFirst() {
        TimePoll early = world.created();
        world.close.close(CREATOR, early.id());
        TimePoll answered =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        world.answer.answer(AMY, answered.id(), TimePollReply.nothingWorks());
        world.events.seen.clear();
        world.clock.set(DEADLINE);

        assertThat(world.advance.closeDue(100)).isZero();

        assertThat(world.polls.find(early.id()).orElseThrow().closeReason()).isEqualTo(TimePollCloseReason.EARLY);
        assertThat(world.polls.find(answered.id()).orElseThrow().closeReason())
                .isEqualTo(TimePollCloseReason.ALL_ANSWERED);
        assertThat(world.events.seen).isEmpty();
    }

    @Test
    void asksTheCreatorToDecideOnceADayAfterClosing() {
        TimePoll poll = world.created();
        world.close.close(CREATOR, poll.id());
        world.events.seen.clear();

        world.clock.advance(Duration.ofHours(23));
        assertThat(world.advance.nudgeDue(100)).as("마감하고 하루가 안 됨").isZero();
        world.clock.advance(Duration.ofHours(1));
        assertThat(world.advance.nudgeDue(100)).isEqualTo(1);
        assertThat(world.advance.nudgeDue(100)).as("같은 날 두 번 돌아도 한 번").isZero();
        world.clock.advance(Duration.ofHours(23));
        assertThat(world.advance.nudgeDue(100)).isZero();
        world.clock.advance(Duration.ofHours(1));
        assertThat(world.advance.nudgeDue(100)).isEqualTo(1);

        assertThat(world.events.seen).containsExactly("nudged " + poll.id(), "nudged " + poll.id());
        assertThat(world.polls.find(poll.id()).orElseThrow().nudgedAt()).isEqualTo(world.clock.instant());
    }

    @Test
    void doesNotNudgeAnOpenOrDecidedPoll() {
        TimePoll open = world.created();
        TimePoll decided =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        world.answer.answer(AMY, decided.id(), TimePollReply.nothingWorks());
        world.decide.decide(
                CREATOR, decided.id(), OCT_15.atTime(18, 0).atZone(SEOUL).toOffsetDateTime(), null);
        world.events.seen.clear();
        world.clock.advance(Duration.ofDays(2));

        assertThat(world.advance.nudgeDue(100)).isZero();
        assertThat(world.events.seen).isEmpty();
        assertThat(world.polls.find(open.id()).orElseThrow().isOpen()).isTrue();
    }

    @Test
    void expiresWhenTheFirstCandidateStartsWithoutADecisionAndKeepsItListedForADay() {
        TimePoll poll = world.created();
        world.close.close(CREATOR, poll.id());
        world.events.seen.clear();
        world.clock.set(FIRST_START.minusSeconds(1));
        assertThat(world.advance.expireDue(100)).isZero();

        world.clock.set(FIRST_START);
        assertThat(world.advance.expireDue(100)).isEqualTo(1);
        assertThat(world.advance.expireDue(100)).isZero();
        assertThat(world.advance.nudgeDue(100)).as("닫힌 뒤에는 확정해 달라고 하지 않는다").isZero();

        assertThat(world.polls.find(poll.id()).orElseThrow().status()).isEqualTo(TimePollStatus.EXPIRED);
        assertThat(world.events.seen).containsExactly("expired " + poll.id());
        assertThat(world.list.list(AMY, world.team))
                .extracting(row -> row.poll().status())
                .containsExactly(TimePollStatus.EXPIRED);
        world.clock.advance(Duration.ofHours(25));
        assertThat(world.list.list(AMY, world.team)).as("닫힘은 하루 보인다(정함 Q-S3)").isEmpty();
    }

    @Test
    void readsTheFirstCandidateOfAWholeDayPollAsMidnight() {
        TimePoll poll = world.create.create(
                CREATOR,
                world.team,
                evening()
                        .dates(OCT_15, OCT_16)
                        .days(1, TimePollReply.of(List.of(TimePollCell.day(OCT_15))))
                        .build());
        world.close.close(CREATOR, poll.id());
        world.clock.set(OCT_15.atStartOfDay(SEOUL).toInstant().minusSeconds(1));
        assertThat(world.advance.expireDue(100)).isZero();

        world.clock.set(OCT_15.atStartOfDay(SEOUL).toInstant());

        assertThat(world.advance.expireDue(100)).isEqualTo(1);
    }

    @Test
    void skipsAPollAnotherWorkerHoldsAndWalksEveryBatch() {
        TimePoll held = world.created();
        TimePoll second = world.created();
        TimePoll third = world.created();
        world.polls.holdLock(held.id());
        world.clock.set(DEADLINE);

        assertThat(world.advance.closeDue(1)).isEqualTo(2);

        assertThat(world.polls.find(held.id()).orElseThrow().isOpen()).isTrue();
        assertThat(world.polls.find(second.id()).orElseThrow().isOpen()).isFalse();
        assertThat(world.polls.find(third.id()).orElseThrow().isOpen()).isFalse();
        assertThatThrownBy(() -> world.advance.closeDue(0)).isInstanceOf(IllegalArgumentException.class);
    }
}
