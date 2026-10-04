package com.jaeychoi.omnime.domain.schedule.team;

import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.AMY;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.BEN;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.CREATOR;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.LEADER;
import static com.jaeychoi.omnime.domain.schedule.team.TeamScheduleWorld.NOW;
import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;
import com.jaeychoi.omnime.domain.schedule.occurrence.OccurrenceOverride;
import com.jaeychoi.omnime.domain.schedule.occurrence.ScheduleOccurrenceOverrides;
import com.jaeychoi.omnime.domain.schedule.sharing.JoinedScheduleQueries;
import com.jaeychoi.omnime.domain.schedule.sharing.ScheduleRole;
import com.jaeychoi.omnime.domain.schedule.team.list.GlanceMyTeamSchedules;
import com.jaeychoi.omnime.domain.schedule.team.list.MyTeamGlance;
import com.jaeychoi.omnime.domain.schedule.usecase.ListScheduleOccurrences;

/**
 * 내 모임 목록의 일정 요약 — 다음 일정은 내 캘린더(주인·멤버)에 든 모임 일정의 아직 끝나지 않은 가장 이른 회차이고, 기다리는 신청은 내가
 * 주인인 일정의 것만 센다. 지금은 2026-10-04 12:00(서울)이다.
 */
class GlanceMyTeamSchedulesTest {

    private static final OffsetDateTime TODAY_NOON = OffsetDateTime.parse("2026-10-04T12:00:00+09:00");
    private static final int LOOKAHEAD_DAYS = 92;

    private final TeamScheduleWorld world = new TeamScheduleWorld();
    private final List<String> calls = new ArrayList<>();
    private final GlanceMyTeamSchedules glance = new GlanceMyTeamSchedules(
            counting(TeamScheduleRecords.class, world.records),
            counting(JoinedScheduleQueries.class, world.schedules),
            new ListScheduleOccurrences(
                    world.schedules,
                    counting(ScheduleOccurrenceOverrides.class, world.overrides),
                    LOOKAHEAD_DAYS,
                    counting(TeamScheduleRecords.class, world.records)),
            LOOKAHEAD_DAYS,
            world.clock);

    @Test
    void picksTheEarliestUpcomingScheduleAndIgnoresOnesThatAlreadyEnded() {
        teamSchedule(CREATOR, "지난 회의", TODAY_NOON.minusDays(1), ScheduleRecurrence.NONE);
        teamSchedule(CREATOR, "다음 주 회의", TODAY_NOON.plusDays(7), ScheduleRecurrence.NONE);
        Schedule sooner = teamSchedule(CREATOR, "모레 회의", TODAY_NOON.plusDays(2), ScheduleRecurrence.NONE);

        MyTeamGlance mine = glance.of(CREATOR, Set.of(world.team)).get(world.team);

        assertThat(mine.next()).hasValueSatisfying(next -> {
            assertThat(next.occurrence().schedule().id()).isEqualTo(sooner.id());
            assertThat(next.occurrence().startAt().toInstant())
                    .isEqualTo(sooner.startAt().toInstant());
            assertThat(next.categoryType()).isEqualTo(TeamCategoryType.PLAIN);
        });
    }

    @Test
    void anOngoingScheduleIsTheNextOne() {
        Schedule ongoing = teamSchedule(CREATOR, "진행 중", TODAY_NOON.minusMinutes(30), ScheduleRecurrence.NONE);
        teamSchedule(CREATOR, "오후 회의", TODAY_NOON.plusHours(3), ScheduleRecurrence.NONE);

        MyTeamGlance mine = glance.of(CREATOR, Set.of(world.team)).get(world.team);

        assertThat(mine.next())
                .hasValueSatisfying(
                        next -> assertThat(next.occurrence().schedule().id()).isEqualTo(ongoing.id()));
    }

    @Test
    void aRecurringScheduleFollowsCancelledAndMovedOccurrences() {
        Schedule daily = teamSchedule(
                CREATOR, "아침 스탠드업", OffsetDateTime.parse("2026-10-01T10:00:00+09:00"), ScheduleRecurrence.DAILY);
        world.overrides.given(daily.id(), OccurrenceOverride.cancelled(LocalDate.parse("2026-10-05")));
        world.overrides.given(
                daily.id(),
                OccurrenceOverride.of(
                        LocalDate.parse("2026-10-06"),
                        OffsetDateTime.parse("2026-10-06T08:00:00+09:00"),
                        OffsetDateTime.parse("2026-10-06T09:00:00+09:00"),
                        false,
                        "앞당긴 스탠드업",
                        null));

        MyTeamGlance mine = glance.of(CREATOR, Set.of(world.team)).get(world.team);

        assertThat(mine.next()).hasValueSatisfying(next -> {
            assertThat(next.occurrence().startAt().toInstant())
                    .isEqualTo(OffsetDateTime.parse("2026-10-06T08:00:00+09:00").toInstant());
            assertThat(next.occurrence().title()).isEqualTo("앞당긴 스탠드업");
        });
    }

    @Test
    void myOwnSkippedOccurrenceIsPassedOverOnlyForMe() {
        Schedule daily = teamSchedule(
                CREATOR, "아침 스탠드업", OffsetDateTime.parse("2026-10-01T10:00:00+09:00"), ScheduleRecurrence.DAILY);
        world.members.join(daily.id(), AMY, ScheduleRole.EDITOR);
        world.records.skip(daily.id(), AMY, LocalDate.parse("2026-10-05"));

        assertThat(startOfNext(AMY)).isEqualTo(OffsetDateTime.parse("2026-10-06T10:00:00+09:00"));
        assertThat(startOfNext(CREATOR)).isEqualTo(OffsetDateTime.parse("2026-10-05T10:00:00+09:00"));
    }

    @Test
    void schedulesOutsideMyCalendarAndHiddenOnesDoNotCount() {
        Schedule invited = teamSchedule(CREATOR, "초대만 받음", TODAY_NOON.plusDays(1), ScheduleRecurrence.NONE);
        world.records.save(TeamScheduleRequest.pending(invited.id(), AMY, TeamRequestKind.INVITE, null, NOW));
        Schedule hidden = teamSchedule(BEN, "숨긴 일정", TODAY_NOON.plusDays(1), ScheduleRecurrence.NONE);
        world.records.hide(hidden.id(), NOW);

        assertThat(glance.of(AMY, Set.of(world.team))).as("참여 요청만 받은 일정").isEmpty();
        assertThat(glance.of(LEADER, Set.of(world.team))).as("모임장이 보기만 하는 일정").isEmpty();
        assertThat(glance.of(BEN, Set.of(world.team))).as("숨긴 일정").isEmpty();
    }

    @Test
    void looksAheadOnlyAsFarAsTheOccurrenceCap() {
        teamSchedule(CREATOR, "먼 일정", TODAY_NOON.plusDays(LOOKAHEAD_DAYS + 1), ScheduleRecurrence.NONE);

        MyTeamGlance far = glance.of(CREATOR, Set.of(world.team)).get(world.team);

        assertThat(far.next()).isEmpty();

        Schedule near =
                teamSchedule(CREATOR, "가까운 일정", TODAY_NOON.plusDays(LOOKAHEAD_DAYS - 1), ScheduleRecurrence.NONE);

        assertThat(glance.of(CREATOR, Set.of(world.team)).get(world.team).next())
                .hasValueSatisfying(
                        next -> assertThat(next.occurrence().schedule().id()).isEqualTo(near.id()));
    }

    @Test
    void countsPendingApplicationsOnlyOnSchedulesIManage() {
        Schedule mine = teamSchedule(CREATOR, "내 일정", TODAY_NOON.plusDays(1), ScheduleRecurrence.NONE);
        world.members.join(mine.id(), AMY, ScheduleRole.EDITOR);
        world.records.save(TeamScheduleRequest.pending(mine.id(), BEN, TeamRequestKind.APPLY, null, NOW));
        world.records.save(TeamScheduleRequest.pending(mine.id(), LEADER, TeamRequestKind.APPLY, null, NOW));
        world.records.save(TeamScheduleRequest.pending(mine.id(), UUID.randomUUID(), TeamRequestKind.APPLY, null, NOW)
                .decided(TeamRequestStatus.DECLINED, CREATOR, NOW));
        Schedule bens = teamSchedule(BEN, "서연 일정", TODAY_NOON.plusDays(2), ScheduleRecurrence.NONE);
        world.members.join(bens.id(), CREATOR, ScheduleRole.EDITOR);
        world.records.save(TeamScheduleRequest.pending(bens.id(), AMY, TeamRequestKind.APPLY, null, NOW));

        assertThat(glance.of(CREATOR, Set.of(world.team)).get(world.team).pendingApplications())
                .isEqualTo(2);
        assertThat(glance.of(AMY, Set.of(world.team)).get(world.team).pendingApplications())
                .as("멤버는 신청을 받지 않는다")
                .isZero();
    }

    @Test
    void readsTheSameNumberOfTimesWhateverTheNumberOfTeams() {
        UUID other = UUID.randomUUID();
        UUID third = UUID.randomUUID();
        teamSchedule(CREATOR, "아침 스탠드업", TODAY_NOON.minusDays(3), ScheduleRecurrence.DAILY);
        teamSchedule(CREATOR, "회고", TODAY_NOON.plusDays(1), ScheduleRecurrence.NONE);

        glance.of(CREATOR, Set.of(world.team));
        List<String> forOne = List.copyOf(calls);
        calls.clear();
        for (UUID team : List.of(other, third)) {
            Schedule daily = teamSchedule(CREATOR, "아침 스탠드업", TODAY_NOON.minusDays(3), ScheduleRecurrence.DAILY);
            world.records.attach(daily.id(), CREATOR, team, TeamAudience.ALL, true);
            Schedule once = teamSchedule(CREATOR, "회고", TODAY_NOON.plusDays(1), ScheduleRecurrence.NONE);
            world.records.attach(once.id(), CREATOR, team, TeamAudience.ALL, true);
        }

        Map<UUID, MyTeamGlance> forThree = glance.of(CREATOR, Set.of(world.team, other, third));

        assertThat(forThree).containsOnlyKeys(world.team, other, third);
        assertThat(calls).containsExactlyInAnyOrderElementsOf(forOne);
        assertThat(forOne)
                .containsExactlyInAnyOrder(
                        "inCalendarOf", "pendingApplicationCountsOf", "findAllByIdIn", "of", "skipsOf");
    }

    private OffsetDateTime startOfNext(UUID userId) {
        return glance.of(userId, Set.of(world.team))
                .get(world.team)
                .next()
                .orElseThrow()
                .occurrence()
                .startAt()
                .atZoneSameInstant(TODAY_NOON.getOffset())
                .toOffsetDateTime();
    }

    /** 이 모임의, 이 사람이 주인인 한 시간짜리 일정. */
    private Schedule teamSchedule(UUID owner, String title, OffsetDateTime startAt, ScheduleRecurrence recurrence) {
        Schedule schedule = world.schedules.save(Schedule.create(
                owner,
                new NewSchedule(
                        title,
                        null,
                        startAt,
                        startAt.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        recurrence,
                        null)));
        world.records.attach(schedule.id(), owner, world.team, TeamAudience.ALL, true);
        return schedule;
    }

    /** 부른 메서드 이름을 적고 그대로 넘긴다 — 조회 수를 센다. */
    private <T> T counting(Class<T> port, T target) {
        return port.cast(Proxy.newProxyInstance(port.getClassLoader(), new Class<?>[] {port}, (proxy, method, args) -> {
            calls.add(method.getName());
            try {
                return method.invoke(target, args);
            } catch (InvocationTargetException failure) {
                throw failure.getCause();
            }
        }));
    }
}
