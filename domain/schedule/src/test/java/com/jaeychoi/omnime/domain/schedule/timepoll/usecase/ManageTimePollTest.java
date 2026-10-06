package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.NOW;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_15;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.SEOUL;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotOwnerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollRemindTooSoonException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 만든 사람의 일 — 지금 마감, 모두 골라 마감 알림, 마감 시각 바꾸기, 다시 알리기(하루 한 번), 그만 모으기. */
class ManageTimePollTest {

    private final TimePollWorld world = new TimePollWorld();
    private final TimePoll poll = world.created();

    @Test
    void closingNowCountsWhoHasNotPickedAsMissing() {
        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());

        TimePoll closed = world.close.close(CREATOR, poll.id());

        assertThat(closed.status()).isEqualTo(TimePollStatus.CLOSED);
        assertThat(closed.closeReason()).isEqualTo(TimePollCloseReason.EARLY);
        assertThat(world.polls.find(poll.id()).orElseThrow().closedAt()).isEqualTo(NOW);
        assertThat(world.events.seen).containsSubsequence("missed " + LEADER, "missed " + BEN);
        assertThat(world.events.seen).doesNotContain("missed " + AMY, "missed " + CREATOR);
        assertThatThrownBy(() -> world.close.close(CREATOR, poll.id())).isInstanceOf(TimePollClosedException.class);
    }

    @Test
    void theLastAnswerTellsTheCreatorEveryoneHasPicked() {
        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());
        world.answer.answer(BEN, poll.id(), TimePollReply.nothingWorks());
        assertThat(world.events.seen).doesNotContain("allAnswered " + poll.id());

        world.answer.answer(LEADER, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 1)));

        assertThat(world.events.seen).contains("allAnswered " + poll.id());
    }

    @Test
    void onlyTheCreatorManagesThePoll() {
        assertThatThrownBy(() -> world.close.close(AMY, poll.id())).isInstanceOf(TimePollNotOwnerException.class);
        assertThatThrownBy(() -> world.remind.remind(AMY, poll.id())).isInstanceOf(TimePollNotOwnerException.class);
        assertThatThrownBy(() -> world.cancel.cancel(AMY, poll.id())).isInstanceOf(TimePollNotOwnerException.class);
        assertThatThrownBy(() -> world.changeDeadline.change(AMY, poll.id(), NOW.plusSeconds(60)))
                .isInstanceOf(TimePollNotOwnerException.class);
        assertThatThrownBy(() -> world.close.close(STRANGER, poll.id())).isInstanceOf(TimePollNotFoundException.class);
        assertThat(world.polls.find(poll.id()).orElseThrow().isOpen()).isTrue();
    }

    @Test
    void movesTheDeadlineBetweenNowAndTheFirstCandidate() {
        Instant later = OCT_15.atTime(17, 0).atZone(SEOUL).toInstant();

        TimePoll changed = world.changeDeadline.change(CREATOR, poll.id(), later);

        assertThat(changed.deadlineAt()).isEqualTo(later);
        assertThat(world.polls.find(poll.id()).orElseThrow().deadlineAt()).isEqualTo(later);
        assertInvalidDeadline(NOW.minusSeconds(1));
        assertInvalidDeadline(OCT_15.atTime(18, 0).atZone(SEOUL).toInstant());
        world.close.close(CREATOR, poll.id());
        assertThatThrownBy(() -> world.changeDeadline.change(CREATOR, poll.id(), later))
                .isInstanceOf(TimePollClosedException.class);
    }

    @Test
    void remindsThoseWhoHaveNotPickedOnceADay() {
        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());

        TimePoll reminded = world.remind.remind(CREATOR, poll.id());

        assertThat(reminded.remindedAt()).isEqualTo(NOW);
        assertThat(world.events.seen).contains("reminded " + LEADER, "reminded " + BEN);
        assertThat(world.events.seen).doesNotContain("reminded " + AMY, "reminded " + CREATOR);
        assertThatThrownBy(() -> world.remind.remind(CREATOR, poll.id()))
                .isInstanceOfSatisfying(TimePollRemindTooSoonException.class, tooSoon -> assertThat(tooSoon.nextAt())
                        .isEqualTo(NOW.plus(Duration.ofHours(24))));

        RemindTimePoll tomorrow = new RemindTimePoll(
                world.polls, world.events, Clock.fixed(NOW.plus(Duration.ofHours(24)), ZoneOffset.UTC));
        assertThat(tomorrow.remind(CREATOR, poll.id()).remindedAt()).isEqualTo(NOW.plus(Duration.ofHours(24)));
    }

    @Test
    void cancelingKeepsThePollVisibleForADayAndTellsEveryoneAsked() {
        TimePoll canceled = world.cancel.cancel(CREATOR, poll.id());

        assertThat(canceled.status()).isEqualTo(TimePollStatus.CANCELED);
        assertThat(canceled.closedAt()).isEqualTo(NOW);
        assertThat(canceled.closeReason()).isNull();
        assertThat(world.events.seen)
                .contains("canceled " + LEADER, "canceled " + AMY, "canceled " + BEN, "canceled " + CREATOR);
        assertThat(world.list.list(AMY, world.team))
                .extracting(row -> row.poll().status())
                .containsExactly(TimePollStatus.CANCELED);
        assertThat(world.requests.list(AMY)).isEmpty();
        assertThatThrownBy(() -> world.cancel.cancel(CREATOR, poll.id())).isInstanceOf(TimePollClosedException.class);
        assertThatThrownBy(() -> world.remind.remind(CREATOR, poll.id())).isInstanceOf(TimePollClosedException.class);
    }

    @Test
    void cancelsAClosedPollToo() {
        world.close.close(CREATOR, poll.id());

        assertThat(world.cancel.cancel(CREATOR, poll.id()).closeReason()).isEqualTo(TimePollCloseReason.EARLY);
    }

    private void assertInvalidDeadline(Instant at) {
        assertThatThrownBy(() -> world.changeDeadline.change(CREATOR, poll.id(), at))
                .isInstanceOfSatisfying(InvalidTimePollException.class, invalid -> assertThat(invalid.reason())
                        .isEqualTo(InvalidTimePollException.Reason.DEADLINE_INVALID));
    }
}
