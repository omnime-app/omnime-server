package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.TOMORROW;
import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.block.BlockPairEvent;
import com.jaeychoi.omnime.domain.schedule.block.BlockPairQueries;
import com.jaeychoi.omnime.domain.schedule.block.SeparateBlockedPair;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.sharing.together.AfterSomeoneLeft;
import com.jaeychoi.omnime.domain.schedule.team.create.NewTeamSchedule;
import com.jaeychoi.omnime.domain.schedule.team.respond.TeamScheduleAnswer;
import com.jaeychoi.omnime.domain.schedule.timepoll.port.InMemoryTimePolls;

/**
 * 차단할 때 묻는 "앞으로의 일정"의 경계 — 시작 시각과 똑같은 순간은 이미 시작한 것이고, 진행 중인 회차는 지난 회차처럼 둔다. 판단은 날짜가
 * 아니라 순간이라 일정의 시간대와 상관없다.
 */
class BlockPairUpcomingBoundaryTest {

    private final TeamScheduleWorld world = new TeamScheduleWorld();

    private Schedule joined(OffsetDateTime start, boolean allDay, String timezone, ScheduleRecurrence recurrence) {
        NewSchedule schedule = new NewSchedule(
                "러닝",
                null,
                start,
                allDay ? start.plusDays(1) : start.plusHours(1),
                allDay,
                timezone,
                null,
                null,
                null,
                List.of(),
                recurrence,
                null);
        Schedule created = world.create.create(
                CREATOR,
                world.team,
                new NewTeamSchedule(schedule, TeamCategoryType.PLAIN, TeamAudience.ALL, List.of(), null));
        world.answer.answer(AMY, created.id(), TeamScheduleAnswer.JOIN);
        return created;
    }

    private List<BlockPairEvent> offeredAt(Instant now) {
        BlockPairQueries queries = new BlockPairQueries() {
            @Override
            public List<UUID> sharedSchedules(UUID owner, UUID member) {
                return world.records.allTeams().stream()
                        .map(ScheduleTeam::scheduleId)
                        .filter(id -> world.members.find(id, member).isPresent())
                        .toList();
            }

            @Override
            public int closePendingRequestsBetween(UUID a, UUID b, Instant at) {
                return 0;
            }

            @Override
            public List<UUID> livePollsAsking(UUID creator, UUID member) {
                return List.of();
            }
        };
        return new SeparateBlockedPair(
                        queries,
                        world.schedules,
                        world.overrides,
                        world.records,
                        world.deleteOrLeave,
                        world.links,
                        AfterSomeoneLeft.nothing(),
                        new InMemoryTimePolls(),
                        Clock.fixed(now, ZoneOffset.UTC))
                .upcoming(CREATOR, AMY);
    }

    @Test
    void aScheduleStartingThisVeryInstantHasAlreadyStarted() {
        joined(TOMORROW, false, "Asia/Seoul", ScheduleRecurrence.NONE);
        Instant start = TOMORROW.toInstant();

        assertThat(offeredAt(start.minusMillis(1))).hasSize(1);
        assertThat(offeredAt(start)).isEmpty();
        assertThat(offeredAt(start.plus(Duration.ofMinutes(1)))).as("진행 중").isEmpty();
    }

    @Test
    void anAllDayScheduleStartsAtMidnightInItsOwnTimezone() {
        OffsetDateTime koreanMidnight = OffsetDateTime.parse("2026-10-06T00:00:00+09:00");
        joined(koreanMidnight, true, "Asia/Seoul", ScheduleRecurrence.NONE);

        assertThat(offeredAt(Instant.parse("2026-10-05T14:59:00Z")))
                .as("한국 자정 1분 전 — UTC로는 아직 10월 5일")
                .hasSize(1);
        assertThat(offeredAt(Instant.parse("2026-10-05T15:00:00Z")))
                .as("한국 자정 — UTC로는 아직 10월 5일이어도 시작했다")
                .isEmpty();
    }

    @Test
    void aScheduleInAnotherTimezoneIsJudgedByTheSameInstant() {
        OffsetDateTime newYork = OffsetDateTime.parse("2026-10-05T10:00:00-04:00");
        joined(newYork, false, "America/New_York", ScheduleRecurrence.NONE);

        assertThat(offeredAt(newYork.toInstant().minusSeconds(1))).hasSize(1);
        assertThat(offeredAt(newYork.toInstant())).isEmpty();
    }

    @Test
    void aSeriesWithAnOccurrenceInProgressOffersItsNextOccurrence() {
        joined(TOMORROW, false, "Asia/Seoul", ScheduleRecurrence.WEEKLY);
        Instant secondOccurrence = TOMORROW.plusWeeks(1).toInstant();

        List<BlockPairEvent> offered = offeredAt(secondOccurrence.plus(Duration.ofMinutes(30)));

        assertThat(offered).singleElement().satisfies(event -> {
            assertThat(event.recurring()).isTrue();
            assertThat(event.nextStartAt()).isEqualTo(TOMORROW.plusWeeks(2).toInstant());
            assertThat(event.remainingCount()).as("끝이 없는 계열").isNull();
        });
    }
}
