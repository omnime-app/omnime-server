package com.jaeychoi.omnime.domain.schedule.usecase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.ExternalCalendarLink;
import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.model.ScheduleRecurrence;

/**
 * 외부 캘린더에서 들여온 일정이 <b>같은 이벤트로 두 번 만들어지지 않는지</b>.
 *
 * <p>이 경로는 다시 보내지는 것이 정상이다. 캘린더 동기화가 일정을 만들 때 서버는 만들었는데
 * 클라이언트가 응답을 못 받는 일이 있고(해독 실패·시간 초과), 그러면 다음 대조가 같은 이벤트를 아직
 * 짝이 없는 것으로 보고 다시 보낸다. 2026-09-04에 그렇게 고유 14건이 55행이 됐다.
 */
class CreateScheduleExternalCalendarTest {

    private static final OffsetDateTime START_AT = OffsetDateTime.parse("2026-09-01T09:00:00Z");

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final CreateSchedule createSchedule =
            new CreateSchedule(schedules, InMemoryScheduleCategoryOwnership.allowingAll());

    @Test
    void keepsTheExternalCalendarLinkOnTheCreatedSchedule() {
        UUID userId = UUID.randomUUID();

        Schedule created = createSchedule.create(userId, importedFrom("apple", "ext-1"));

        assertEquals("apple", created.externalCalendar().provider());
        assertEquals("ext-1", created.externalCalendar().eventId());
    }

    @Test
    void returnsTheExistingScheduleWhenTheSameEventIsSentAgain() {
        UUID userId = UUID.randomUUID();
        Schedule first = createSchedule.create(userId, importedFrom("apple", "ext-1"));

        Schedule second = createSchedule.create(userId, importedFrom("apple", "ext-1"));

        assertEquals(first.id(), second.id());
        assertEquals(
                1,
                schedules
                        .findOverlapping(userId, START_AT.minusDays(1), START_AT.plusDays(1))
                        .size());
    }

    /** 재시도인지 사용자가 그 사이 고친 것인지 가를 수 없다. 고친 쪽을 지우는 것이 더 나쁘다. */
    @Test
    void doesNotOverwriteTheExistingScheduleWithTheRetriedPayload() {
        UUID userId = UUID.randomUUID();
        Schedule first = createSchedule.create(userId, importedFrom("apple", "ext-1"));

        Schedule second = createSchedule.create(
                userId,
                new NewSchedule(
                        "제목이 바뀐 재시도",
                        null,
                        START_AT,
                        START_AT.plusHours(1),
                        false,
                        "Asia/Seoul",
                        null,
                        null,
                        null,
                        List.of(),
                        ScheduleRecurrence.NONE,
                        null,
                        new ExternalCalendarLink("apple", "ext-1")));

        assertEquals(first.title(), second.title());
    }

    /** 짝이 다르면 남남이다. 제공자가 다른 같은 식별자도 마찬가지다. */
    @Test
    void treatsADifferentEventAsADifferentSchedule() {
        UUID userId = UUID.randomUUID();
        Schedule first = createSchedule.create(userId, importedFrom("apple", "ext-1"));

        Schedule other = createSchedule.create(userId, importedFrom("apple", "ext-2"));
        Schedule sameIdOtherProvider = createSchedule.create(userId, importedFrom("google", "ext-1"));

        assertNotEquals(first.id(), other.id());
        assertNotEquals(first.id(), sameIdOtherProvider.id());
    }

    /** 다른 사용자의 기기에서 온 같은 식별자를 남의 일정으로 읽으면 안 된다. */
    @Test
    void doesNotReuseAnotherUsersSchedule() {
        UUID owner = UUID.randomUUID();
        UUID other = UUID.randomUUID();
        Schedule mine = createSchedule.create(owner, importedFrom("apple", "ext-1"));

        Schedule theirs = createSchedule.create(other, importedFrom("apple", "ext-1"));

        assertNotEquals(mine.id(), theirs.id());
        assertEquals(other, theirs.userId());
    }

    /** 짝이 없는 일정은 여느 때처럼 매번 새로 만들어진다. 앱에서 손으로 만든 일정이 전부 여기다. */
    @Test
    void stillCreatesEveryTimeWhenThereIsNoLink() {
        UUID userId = UUID.randomUUID();
        NewSchedule input = new NewSchedule(
                "회의", null, START_AT, START_AT.plusHours(1), false, "Asia/Seoul", null, null, List.of());

        Schedule first = createSchedule.create(userId, input);
        Schedule second = createSchedule.create(userId, input);

        assertNotEquals(first.id(), second.id());
        assertTrue(first.externalCalendar().provider() == null);
    }

    private NewSchedule importedFrom(String provider, String eventId) {
        return new NewSchedule(
                "병원",
                null,
                START_AT,
                START_AT.plusHours(1),
                false,
                "Asia/Seoul",
                null,
                null,
                null,
                List.of(),
                ScheduleRecurrence.NONE,
                null,
                new ExternalCalendarLink(provider, eventId));
    }
}
