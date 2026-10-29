package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_15;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_16;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollAnswerChangedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollClosedException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollNotFoundException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollMember;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 바로 보낸 내 답 되돌리기 — 앞의 답으로, 처음이었으면 고르지 않은 상태로. 마감하지 않고, 마감한 조율은 되돌리지 않는다. */
class RestoreTimePollAnswerTest {

    private final TimePollWorld world = new TimePollWorld();
    private final TimePoll poll = world.created();
    private final RestoreTimePollAnswer restore = new RestoreTimePollAnswer(world.polls, Clock.systemUTC());

    @Test
    void putsBackTheEarlierAnswer() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 2)));
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_16, 19, 0, 2)));

        restore.restore(
                AMY,
                poll.id(),
                TimePollReply.of(slots(OCT_16, 19, 0, 2)),
                Optional.of(TimePollReply.of(slots(OCT_15, 18, 0, 2))));

        assertThat(world.polls.cellsOf(poll.id()).get(AMY))
                .containsExactlyInAnyOrderElementsOf(slots(OCT_15, 18, 0, 2));
        assertThat(memberOf(AMY).answer()).isEqualTo(TimePollAnswer.AVAILABLE);
    }

    @Test
    void withdrawsAFirstAnswer() {
        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());

        restore.restore(AMY, poll.id(), TimePollReply.nothingWorks(), Optional.empty());

        assertThat(memberOf(AMY).pending()).isTrue();
        assertThat(memberOf(AMY).answeredAt()).isNull();
        assertThat(world.polls.cellsOf(poll.id())).doesNotContainKey(AMY);
        assertThat(world.polls.find(poll.id()).orElseThrow().status()).isEqualTo(TimePollStatus.OPEN);
    }

    @Test
    void doesNotTouchAClosedPoll() {
        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());
        world.polls.close(poll.id(), TimePollCloseReason.ALL_ANSWERED, java.time.Instant.now());

        assertThatThrownBy(() -> restore.restore(AMY, poll.id(), TimePollReply.nothingWorks(), Optional.empty()))
                .isInstanceOf(TimePollClosedException.class);
        assertThat(memberOf(AMY).answer()).isEqualTo(TimePollAnswer.NONE);
    }

    @Test
    void hidesThePollFromAnyoneNotAsked() {
        assertThatThrownBy(() -> restore.restore(STRANGER, poll.id(), TimePollReply.nothingWorks(), Optional.empty()))
                .isInstanceOf(TimePollNotFoundException.class);
    }

    /** 바로 보낸 뒤 다시 답했다 — 앞의 답으로 돌리면 나중의 답을 덮으니 아무것도 쓰지 않는다. */
    @Test
    void refusesWhenTheAnswerWasChangedSince() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 2)));
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_16, 19, 0, 2)));

        assertThatThrownBy(() ->
                        restore.restore(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 2)), Optional.empty()))
                .isInstanceOf(TimePollAnswerChangedException.class);
        assertThat(world.polls.cellsOf(poll.id()).get(AMY))
                .containsExactlyInAnyOrderElementsOf(slots(OCT_16, 19, 0, 2));
    }

    @Test
    void refusesWhenTheAnswerKindChangedSince() {
        world.answer.answer(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 2)));
        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());

        assertThatThrownBy(() ->
                        restore.restore(AMY, poll.id(), TimePollReply.of(slots(OCT_15, 18, 0, 2)), Optional.empty()))
                .isInstanceOf(TimePollAnswerChangedException.class);
        assertThat(memberOf(AMY).answer()).isEqualTo(TimePollAnswer.NONE);
    }

    private TimePollMember memberOf(UUID userId) {
        return world.polls.membersOf(poll.id()).stream()
                .filter(member -> member.userId().equals(userId))
                .findFirst()
                .orElseThrow();
    }
}
