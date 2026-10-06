package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.NOW;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.STRANGER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.evening;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.tuple;

import java.time.Duration;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.team.TeamLifecycle;
import com.jaeychoi.omnime.domain.schedule.team.TeamUnavailableException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.MyTimePollRequest;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollRow;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 모임 화면 "시간 모으는 중" 칸과 확인할 요청의 시간 투표. */
class ListTimePollsTest {

    private final TimePollWorld world = new TimePollWorld();

    @Test
    void listsThePollsIWasAskedWithMyAnswerAndTheCount() {
        TimePoll toAll = world.created();
        TimePoll onlyAmy =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        world.answer.answer(AMY, toAll.id(), TimePollReply.nothingWorks());

        assertThat(world.list.list(AMY, world.team))
                .extracting(
                        row -> row.poll().id(),
                        TimePollRow::myAnswer,
                        TimePollRow::answeredCount,
                        TimePollRow::memberCount)
                .containsExactlyInAnyOrder(
                        tuple(toAll.id(), TimePollAnswer.NONE, 2, 4),
                        tuple(onlyAmy.id(), TimePollAnswer.PENDING, 1, 2));
        assertThat(world.list.list(BEN, world.team))
                .as("고른 멤버 투표는 신청 받기면 물어보지 않은 멤버에게도 신청할 수 있게 보인다(정함 Q-S1)")
                .extracting(row -> row.poll().id(), TimePollRow::myAnswer, TimePollRow::canApply)
                .containsExactlyInAnyOrder(
                        tuple(toAll.id(), TimePollAnswer.PENDING, false), tuple(onlyAmy.id(), null, true));
        assertThat(world.list.list(BEN, world.team).getFirst().creatorName()).isEqualTo("민지");
        assertThatThrownBy(() -> world.list.list(STRANGER, world.team)).isInstanceOf(TeamUnavailableException.class);
    }

    @Test
    void keepsEndedPollsForADay() {
        TimePoll poll = world.created();
        world.polls.put(withStatus(poll, TimePollStatus.CANCELED, NOW.minus(Duration.ofHours(23))));
        assertThat(world.list.list(AMY, world.team)).hasSize(1);

        world.polls.put(withStatus(poll, TimePollStatus.CANCELED, NOW.minus(Duration.ofHours(25))));

        assertThat(world.list.list(AMY, world.team)).isEmpty();
    }

    @Test
    void asksMeToPickOnlyWhileIAmPendingInAnActiveTeam() {
        TimePoll poll = world.created();

        assertThat(world.requests.list(AMY))
                .extracting(item -> item.poll().id(), item -> item.team().name(), MyTimePollRequest::creatorName)
                .containsExactly(tuple(poll.id(), "디자인팀", "민지"));
        assertThat(world.requests.list(CREATOR)).isEmpty();

        world.answer.answer(AMY, poll.id(), TimePollReply.nothingWorks());
        assertThat(world.requests.list(AMY)).isEmpty();

        assertThat(world.requests.list(BEN)).hasSize(1);
        world.teams.changeStatus(world.team, TeamLifecycle.ARCHIVED);
        assertThat(world.requests.list(BEN)).isEmpty();
    }

    private static TimePoll withStatus(TimePoll poll, TimePollStatus status, java.time.Instant at) {
        return new TimePoll(
                poll.id(),
                poll.teamId(),
                poll.createdBy(),
                poll.title(),
                poll.categoryType(),
                poll.audience(),
                poll.applyOpen(),
                poll.unit(),
                poll.dateMode(),
                poll.dates(),
                poll.rangeStart(),
                poll.rangeEnd(),
                poll.windowStart(),
                poll.windowEnd(),
                poll.durationMinutes(),
                poll.durationDays(),
                poll.timezone(),
                poll.deadlineAt(),
                poll.location(),
                poll.notes(),
                poll.reminderMinutesBeforeList(),
                status,
                null,
                at,
                null,
                null,
                null,
                null,
                poll.createdAt(),
                at);
    }
}
