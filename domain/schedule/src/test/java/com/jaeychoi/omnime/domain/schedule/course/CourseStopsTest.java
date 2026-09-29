package com.jaeychoi.omnime.domain.schedule.course;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import org.junit.jupiter.api.Test;

import com.jaeychoi.omnime.domain.schedule.model.NewSchedule;
import com.jaeychoi.omnime.domain.schedule.model.Schedule;
import com.jaeychoi.omnime.domain.schedule.port.ItineraryCategories;
import com.jaeychoi.omnime.domain.schedule.usecase.InMemoryScheduleRepository;

/** 코스 더하기·고치기·지우기. 여정 10월 3일(토) ~ 5일(월), 한도 3곳·이름 10자. */
class CourseStopsTest {

    private static final UUID USER = UUID.randomUUID();
    private static final UUID TRIP_CATEGORY = UUID.randomUUID();
    private static final LocalDate DAY1 = LocalDate.of(2026, 10, 3);
    private static final LocalDate DAY2 = LocalDate.of(2026, 10, 4);

    private final InMemoryScheduleRepository schedules = new InMemoryScheduleRepository();
    private final InMemoryCourseStops stops = new InMemoryCourseStops();
    private final ItineraryCategories itineraries = user -> Set.of(TRIP_CATEGORY);
    private final CourseStopLimits limits = new CourseStopLimits(3, 10, 100, 200);
    private final Clock clock = Clock.fixed(Instant.parse("2026-09-27T00:00:00Z"), ZoneOffset.UTC);

    private final AddCourseStops add = new AddCourseStops(schedules, itineraries, stops, limits, clock);
    private final ChangeCourseStop change = new ChangeCourseStop(schedules, itineraries, stops, limits);
    private final DeleteCourseStop delete = new DeleteCourseStop(schedules, itineraries, stops);

    @Test
    void stopsAreOrderedByDayThenTimeWithUntimedLast() {
        Schedule trip = trip();

        List<CourseStop> added = add.add(
                USER,
                trip.id(),
                List.of(draft(DAY2, "09:00", "성산일출봉"), draft(DAY1, null, "편의점"), draft(DAY1, "11:00", "새별오름")));

        assertThat(added).extracting(CourseStop::title).containsExactly("새별오름", "편의점", "성산일출봉");
    }

    /** 붙여넣은 여러 줄은 보낸 차례를 지킨다 — 같은 시각·시간 미정 줄도. */
    @Test
    void aBatchKeepsTheOrderItWasSentIn() {
        Schedule trip = trip();

        List<CourseStop> added = add.add(
                USER, trip.id(), List.of(draft(DAY1, null, "하나"), draft(DAY1, null, "둘"), draft(DAY1, null, "셋")));

        assertThat(added).extracting(CourseStop::title).containsExactly("하나", "둘", "셋");
    }

    /** 한 줄이라도 기간 밖이면 하나도 넣지 않는다. */
    @Test
    void oneStopOutsideTheTripAddsNothing() {
        Schedule trip = trip();

        assertThatThrownBy(() -> add.add(
                        USER,
                        trip.id(),
                        List.of(draft(DAY1, "11:00", "새별오름"), draft(LocalDate.of(2026, 10, 7), null, "우도"))))
                .isInstanceOf(CourseStopOutOfRangeException.class);
        assertThat(stops.of(trip.id())).isEmpty();
    }

    /** AI 제안이 담은 코스는 기간 밖의 날도 받는다 — 앱이 "기간 밖 코스"로 보여 준다. 한도와 여정인지는 그대로 본다. */
    @Test
    void aProposalsCourseMayFallOutsideTheTrip() {
        Schedule trip = trip();

        List<CourseStop> added = add.addFromProposal(
                USER, trip.id(), List.of(draft(DAY1, "11:00", "새별오름"), draft(LocalDate.of(2026, 10, 7), null, "우도")));

        assertThat(added).extracting(CourseStop::title).containsExactly("새별오름", "우도");
        assertThatThrownBy(() ->
                        add.addFromProposal(USER, trip.id(), List.of(draft(DAY1, null, "하나"), draft(DAY1, null, "둘"))))
                .isInstanceOf(TooManyCourseStopsException.class);
    }

    @Test
    void anotherKindOfScheduleCannotHoldStops() {
        Schedule meeting = schedules.save(Schedule.create(USER, schedule(UUID.randomUUID())));

        assertThatThrownBy(() -> add.add(USER, meeting.id(), List.of(draft(DAY1, null, "회의실"))))
                .isInstanceOf(NotItineraryScheduleException.class);
    }

    @Test
    void theLimitStopsGrowthOnly() {
        Schedule trip = trip();
        add.add(USER, trip.id(), List.of(draft(DAY1, null, "하나"), draft(DAY1, null, "둘"), draft(DAY1, null, "셋")));

        assertThatThrownBy(() -> add.add(USER, trip.id(), List.of(draft(DAY1, null, "넷"))))
                .isInstanceOf(TooManyCourseStopsException.class);
        CourseStop first = stops.of(trip.id()).getFirst();
        assertThat(change.change(USER, trip.id(), first.id(), draft(DAY1, "10:00", "하나")))
                .hasSize(3);
    }

    @Test
    void aNewTitleLongerThanTheLimitIsRejected() {
        Schedule trip = trip();

        assertThatThrownBy(() -> add.add(USER, trip.id(), List.of(draft(DAY1, null, "제주 한림읍 협재해변 주차장"))))
                .isInstanceOf(InvalidCourseStopException.class);
    }

    /** 이모지 하나는 한 글자다(코드 포인트). UTF-16으로 세면 앱이 받아 준 글을 서버가 거절한다. */
    @Test
    void emojiCountAsOneCharacterEach() {
        Schedule trip = trip();

        assertThat(add.add(USER, trip.id(), List.of(draft(DAY1, null, "🏝".repeat(10)))))
                .hasSize(1);
        assertThatThrownBy(() -> add.add(USER, trip.id(), List.of(draft(DAY1, null, "🏝".repeat(11)))))
                .isInstanceOf(InvalidCourseStopException.class);
    }

    /** 기간을 줄여 밖에 남은 줄도 메모·시각은 고칠 수 있다. 날을 기간 밖으로 옮기는 것만 막는다. */
    @Test
    void aStopLeftOutsideTheTripCanStillBeEditedButNotMovedOutside() {
        Schedule trip = trip();
        CourseStop day2 =
                add.add(USER, trip.id(), List.of(draft(DAY2, "09:00", "성산일출봉"))).getFirst();
        schedules.save(trip.applying(new com.jaeychoi.omnime.domain.schedule.model.ScheduleUpdate(
                null, null, null, at("2026-10-04T00:00:00+09:00"), null, null, null, null, null)));

        List<CourseStop> changed =
                change.change(USER, trip.id(), day2.id(), new CourseStopDraft(DAY2, null, "성산일출봉", null, "해 뜨기 전"));

        assertThat(changed.getFirst().memo()).isEqualTo("해 뜨기 전");
        assertThat(changed.getFirst().time()).isNull();
        assertThatThrownBy(() ->
                        change.change(USER, trip.id(), day2.id(), draft(LocalDate.of(2026, 10, 5), null, "성산일출봉")))
                .isInstanceOf(CourseStopOutOfRangeException.class);
    }

    @Test
    void deletingAStopThatIsGoneReportsNotFound() {
        Schedule trip = trip();
        CourseStop stop =
                add.add(USER, trip.id(), List.of(draft(DAY1, null, "편의점"))).getFirst();

        delete.delete(USER, trip.id(), stop.id());

        assertThat(stops.of(trip.id())).isEmpty();
        assertThatThrownBy(() -> delete.delete(USER, trip.id(), stop.id()))
                .isInstanceOf(CourseStopNotFoundException.class);
    }

    private Schedule trip() {
        return schedules.save(Schedule.create(USER, schedule(TRIP_CATEGORY)).asItinerary());
    }

    private static NewSchedule schedule(UUID categoryId) {
        return new NewSchedule(
                "제주 여행",
                null,
                at("2026-10-03T00:00:00+09:00"),
                at("2026-10-06T00:00:00+09:00"),
                true,
                "Asia/Seoul",
                null,
                null,
                categoryId,
                List.of(),
                null,
                null);
    }

    private static CourseStopDraft draft(LocalDate day, String time, String title) {
        return new CourseStopDraft(day, time == null ? null : LocalTime.parse(time), title, null, null);
    }

    private static OffsetDateTime at(String value) {
        return OffsetDateTime.parse(value);
    }
}
