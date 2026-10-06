package com.jaeychoi.omnime.domain.schedule.timepoll.usecase;

import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.NOW;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_15;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.OCT_17;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.SEOUL;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.evening;
import static com.jaeychoi.omnime.domain.schedule.timepoll.usecase.TimePollWorld.slots;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Duration;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.team.TeamMemberRole;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.InvalidTimePollException;
import com.jaeychoi.omnime.domain.schedule.timepoll.exception.TimePollReplaceInvalidException;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.MyTimePollRequest;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePoll;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollCloseReason;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollReply;
import com.jaeychoi.omnime.domain.schedule.timepoll.model.TimePollStatus;

/** 다른 날짜로 다시 묻기 — 옛 투표를 알림 없이 닫고(CANCELED, REPLACED), 정기 작업에서 빼고, 맞지 않는 옛 투표는 거절한다. */
class ReplaceTimePollTest {

    private final TimePollWorld world = new TimePollWorld();

    /** 10월 17일만, 오후 6시~10시 사이 2시간. */
    private TimePoll reask(UUID old) {
        return world.create.create(
                CREATOR,
                world.team,
                evening()
                        .dates(OCT_17)
                        .answer(TimePollReply.of(slots(OCT_17, 18, 0, 4)))
                        .replacing(old)
                        .build());
    }

    @Test
    void closesAClosedPollSilentlyAndTakesItOutOfTheScheduledWork() {
        TimePoll old = world.created();
        world.close.close(CREATOR, old.id());
        world.events.seen.clear();
        world.clock.advance(Duration.ofHours(2));

        TimePoll fresh = reask(old.id());

        TimePoll closed = world.polls.find(old.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(TimePollStatus.CANCELED);
        assertThat(closed.closeReason()).isEqualTo(TimePollCloseReason.REPLACED);
        assertThat(closed.closedAt()).as("마감한 때 그대로").isEqualTo(NOW);
        assertThat(world.events.seen)
                .as("옛 투표의 취소 알림은 없고 새 투표의 물어봐요만")
                .containsExactly("asked " + LEADER, "asked " + AMY, "asked " + BEN);
        assertThat(fresh.isOpen()).isTrue();

        world.events.seen.clear();
        world.clock.advance(Duration.ofDays(2));
        assertThat(world.advance.nudgeDue(100)).as("하루 한 번 확정해 주세요").isZero();
        world.clock.set(OCT_15.atTime(18, 0).atZone(SEOUL).toInstant());
        assertThat(world.advance.expireDue(100)).as("첫 후보가 와도 닫힘 알림 없음").isZero();
        assertThat(world.events.seen).isEmpty();
        assertThat(world.polls.find(old.id()).orElseThrow().status()).isEqualTo(TimePollStatus.CANCELED);
    }

    @Test
    void closesAnOpenPollAndDropsItFromMyRequests() {
        TimePoll old = world.created();
        world.clock.advance(Duration.ofMinutes(5));

        TimePoll fresh = reask(old.id());

        TimePoll closed = world.polls.find(old.id()).orElseThrow();
        assertThat(closed.status()).isEqualTo(TimePollStatus.CANCELED);
        assertThat(closed.closeReason()).isEqualTo(TimePollCloseReason.REPLACED);
        assertThat(closed.closedAt()).isEqualTo(world.clock.instant());
        assertThat(world.requests.list(AMY))
                .extracting(request -> request.poll().id())
                .containsExactly(fresh.id());
        for (UUID viewer : new UUID[] {AMY, CREATOR}) {
            assertThat(world.list.list(viewer, world.team))
                    .as("모임 목록에서 바로 빠진다(만든 사람에게도) — 새 투표가 그 자리를 맡는다")
                    .extracting(row -> row.poll().id())
                    .containsExactly(fresh.id());
        }
        assertThat(world.view.view(AMY, old.id(), SEOUL).poll().closeReason())
                .as("상세는 그대로 열린다(알림에서 들어올 수 있다)")
                .isEqualTo(TimePollCloseReason.REPLACED);
        assertThat(world.requests.list(AMY)).extracting(MyTimePollRequest::poll).hasSize(1);
    }

    @Test
    void stillListsAPollSomeoneCanceledByHandForADay() {
        TimePoll canceled = world.created();
        TimePoll replaced = world.created();
        world.cancel.cancel(CREATOR, canceled.id());
        TimePoll fresh = reask(replaced.id());

        assertThat(world.list.list(AMY, world.team))
                .extracting(row -> row.poll().id())
                .containsExactlyInAnyOrder(canceled.id(), fresh.id());
        world.clock.advance(Duration.ofHours(25));
        assertThat(world.list.list(AMY, world.team))
                .extracting(row -> row.poll().id())
                .containsExactly(fresh.id());
    }

    @Test
    void refusesAPollThatIsNotMineInThisTeamAndStillLive() {
        TimePoll amys = world.create.create(AMY, world.team, evening().build());
        UUID otherTeam = world.teams.team("등산모임", CREATOR);
        world.teams.join(otherTeam, AMY, TeamMemberRole.MEMBER);
        TimePoll elsewhere = world.create.create(CREATOR, otherTeam, evening().build());
        TimePoll canceled = world.created();
        world.cancel.cancel(CREATOR, canceled.id());
        TimePoll decided =
                world.create.create(CREATOR, world.team, evening().selected(AMY).build());
        world.answer.answer(AMY, decided.id(), TimePollReply.nothingWorks());
        world.decide.decide(
                CREATOR, decided.id(), OCT_15.atTime(18, 0).atZone(SEOUL).toOffsetDateTime(), null);
        TimePoll expired =
                world.create.create(CREATOR, world.team, evening().selected(BEN).build());
        world.answer.answer(BEN, expired.id(), TimePollReply.nothingWorks());
        world.events.seen.clear();
        world.clock.set(OCT_15.atTime(18, 0).atZone(SEOUL).toInstant());
        world.advance.expireDue(100);
        assertThat(world.polls.find(expired.id()).orElseThrow().status()).isEqualTo(TimePollStatus.EXPIRED);
        world.clock.set(NOW);
        world.events.seen.clear();

        for (UUID old :
                new UUID[] {amys.id(), elsewhere.id(), canceled.id(), decided.id(), expired.id(), UUID.randomUUID()}) {
            assertThatThrownBy(() -> reask(old)).as(old.toString()).isInstanceOf(TimePollReplaceInvalidException.class);
        }
        assertThat(world.polls.find(amys.id()).orElseThrow().status()).isEqualTo(TimePollStatus.OPEN);
        assertThat(world.polls.find(elsewhere.id()).orElseThrow().status()).isEqualTo(TimePollStatus.OPEN);
        assertThat(world.polls.find(decided.id()).orElseThrow().status()).isEqualTo(TimePollStatus.DECIDED);
        assertThat(world.requests.list(AMY))
                .as("거절되면 새 투표도 없다")
                .extracting(request -> request.poll().id())
                .containsExactlyInAnyOrder(elsewhere.id());
        assertThat(world.events.seen).isEmpty();
    }

    @Test
    void leavesTheOldPollAloneWhenTheNewOneIsRefused() {
        TimePoll old = world.created();
        world.close.close(CREATOR, old.id());

        assertThatThrownBy(() -> world.create.create(
                        CREATOR,
                        world.team,
                        evening().dates(OCT_17).answer(null).replacing(old.id()).build()))
                .isInstanceOf(InvalidTimePollException.class);

        TimePoll same = world.polls.find(old.id()).orElseThrow();
        assertThat(same.status()).isEqualTo(TimePollStatus.CLOSED);
        assertThat(same.closeReason()).isEqualTo(TimePollCloseReason.EARLY);
    }
}
