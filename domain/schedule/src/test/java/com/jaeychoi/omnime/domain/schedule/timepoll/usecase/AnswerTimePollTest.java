package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.NOW;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_15;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_16;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.evening;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slot;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;
import org.springframework.transaction.annotation.Transactional;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollLastAnswerException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCell;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 되는 시간 고르기(설계 4절 ②) — 통째로 갈아 끼우기, "없어요", 후보 밖 칸, 물어본 사람만, 마지막 답에 마감. */
class AnswerTimePollTest {

    private final TimePollWorld world = new TimePollWorld();
    private final TimePoll poll = world.created();

    @Test
    void replacesTheWholeAnswerEachTime() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));

        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_16, 19, 0, 2)));

        assertThat(world.polls.cellsOf(poll.id()).get(AMY))
                .containsExactlyInAnyOrderElementsOf(slots(OCT_16, 19, 0, 2));
        assertThat(memberOf(AMY).answer()).isEqualTo(TimePollAnswer.AVAILABLE);
        assertThat(memberOf(AMY).answeredAt()).isEqualTo(NOW);
        assertThat(world.polls.locks).containsExactly(poll.id(), poll.id());
    }

    @Test
    void nothingWorksClearsThePaintedCells() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));

        TimePoll after = world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());

        assertThat(after.status()).isEqualTo(TimePollStatus.OPEN);
        assertThat(memberOf(AMY).answer()).isEqualTo(TimePollAnswer.NONE);
        assertThat(world.polls.cellsOf(poll.id())).doesNotContainKey(AMY);
    }

    @Test
    void refusesAnEmptyOrMixedAnswer() {
        assertInvalid(TimePollReply.of(List.of()), InvalidTimePollException.Reason.ANSWER_INVALID);
        assertInvalid(
                new TimePollReply(true, List.of(slot(OCT_15, 18, 0))), InvalidTimePollException.Reason.ANSWER_INVALID);
        assertThat(memberOf(AMY).pending()).isTrue();
    }

    @Test
    void refusesCellsOutsideTheCandidates() {
        assertInvalid(TimePollReply.of(List.of(slot(OCT_15, 22, 0))), InvalidTimePollException.Reason.CELL_OUTSIDE);
        assertInvalid(TimePollReply.of(List.of(slot(OCT_15, 18, 15))), InvalidTimePollException.Reason.CELL_OUTSIDE);
        assertInvalid(
                TimePollReply.of(List.of(slot(OCT_15.plusDays(5), 18, 0))),
                InvalidTimePollException.Reason.CELL_OUTSIDE);
        assertInvalid(
                TimePollReply.of(List.of(TimePollCell.day(OCT_15))), InvalidTimePollException.Reason.CELL_OUTSIDE);
        assertThat(world.polls.cellsOf(poll.id())).doesNotContainKey(AMY);
    }

    @Test
    void hidesThePollFromAnyoneNotAsked() {
        TimePoll selected =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());

        assertThatThrownBy(() -> world.answer.answer(BEN, selected.id(), TimePollReply.nothingWorks()))
                .isInstanceOf(TimePollNotFoundException.class);
        assertThatThrownBy(() -> world.answer.answer(STRANGER, poll.id(), TimePollReply.nothingWorks()))
                .isInstanceOf(TimePollNotFoundException.class);
        assertThatThrownBy(() -> world.answer.answer(AMY, UUID.randomUUID(), TimePollReply.nothingWorks()))
                .isInstanceOf(TimePollNotFoundException.class);
    }

    @Test
    void closesWithTheLastAnswerAndThenRefusesAnswers() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));
        TimePoll stillOpen = world.answer.answer(BEN, poll.id(), TimePollReply.nothingWorks());
        assertThat(stillOpen.status()).isEqualTo(TimePollStatus.OPEN);

        TimePoll closed = world.answer.answer(LEADER, poll.id(), TimePollReply.of(slots(OCT_16, 20, 0, 4)));

        assertThat(closed.status()).isEqualTo(TimePollStatus.CLOSED);
        assertThat(closed.closeReason()).isEqualTo(TimePollCloseReason.ALL_ANSWERED);
        assertThat(world.polls.find(poll.id()).orElseThrow().closedAt()).isEqualTo(NOW);
        assertThatThrownBy(() -> world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks()))
                .isInstanceOfSatisfying(TimePollClosedException.class, e -> assertThat(e.status())
                        .isEqualTo(TimePollStatus.CLOSED));
    }

    /** Omni가 바로 보내는 답 — 마지막 답이면 아무것도 쓰지 않고 던진다. 마감도 알림도 없다. */
    @Test
    void answeringUnlessLastRefusesTheLastAnswerWithoutWriting() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));
        world.answer.answer(BEN, poll.id(), TimePollReply.nothingWorks());

        assertThatThrownBy(() ->
                        world.answer.answerUnlessLast(LEADER, poll.id(), TimePollReply.of(slots(OCT_16, 20, 0, 4))))
                .isInstanceOf(TimePollLastAnswerException.class);

        assertThat(memberOf(LEADER).pending()).isTrue();
        assertThat(world.polls.find(poll.id()).orElseThrow().status()).isEqualTo(TimePollStatus.OPEN);
    }

    @Test
    void answeringUnlessLastWritesWhileOthersArePending() {
        TimePoll open = world.answer.answerUnlessLast(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 4)));

        assertThat(open.status()).isEqualTo(TimePollStatus.OPEN);
        assertThat(memberOf(AMY).answer()).isEqualTo(TimePollAnswer.AVAILABLE);
    }

    @Test
    void theCreatorMayChangeTheirAnswerWhileOpen() {
        world.answer.answer(CREATOR, poll.id(), TimePollReply.of(List.of(slot(OCT_16, 21, 30))));

        assertThat(world.polls.cellsOf(poll.id()).get(CREATOR)).containsExactly(slot(OCT_16, 21, 30));
    }

    @Test
    void answersInOneTransaction() throws NoSuchMethodException {
        Method answer = AnswerTimePoll.class.getMethod("answer", UUID.class, UUID.class, TimePollReply.class);

        assertThat(answer.isAnnotationPresent(Transactional.class)).isTrue();
        assertThat(AnswerTimePoll.class
                        .getMethod("answerUnlessLast", UUID.class, UUID.class, TimePollReply.class)
                        .isAnnotationPresent(Transactional.class))
                .as("마지막 답인지 잠근 투표에서 본다")
                .isTrue();
    }

    private TimePollMember memberOf(UUID userId) {
        return world.polls.membersOf(poll.id()).stream()
                .filter(member -> member.userId().equals(userId))
                .findFirst()
                .orElseThrow();
    }

    private void assertInvalid(TimePollReply reply, InvalidTimePollException.Reason reason) {
        assertThatThrownBy(() -> world.answer.answer(AMY, poll.id(), reply))
                .isInstanceOfSatisfying(InvalidTimePollException.class, e -> assertThat(e.reason())
                        .isEqualTo(reason));
    }
}
