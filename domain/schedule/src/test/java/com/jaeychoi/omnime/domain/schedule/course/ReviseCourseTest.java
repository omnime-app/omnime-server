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

/** AI 제안 "코스 고치기"의 반영. 여정 10월 3일(토) ~ 5일(월), 한도 3곳·이름 10자. */
class ReviseCourseTest {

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
    private final ReviseCourse revise = new ReviseCourse(schedules, itineraries, stops, limits, clock);

    private final Schedule trip =
            schedules.save(Schedule.create(USER, trip(TRIP_CATEGORY)).asItinerary());

    /** 더하기·바꾸기·빼기를 한 번에. 바꾼 곳의 메모는 지킨다 — 모델은 메모를 보지 않는다. */
    @Test
    void addsChangesAndRemovesTogetherKeepingTheMemo() {
        CourseStop cafe = add.add(
                        USER, trip.id(), List.of(new CourseStopDraft(DAY1, time("10:00"), "안목 카페", null, "창가")))
                .getFirst();
        CourseStop tofu = add.add(USER, trip.id(), List.of(draft(DAY2, null, "초당 순두부"))).stream()
                .filter(stop -> stop.title().equals("초당 순두부"))
                .findFirst()
                .orElseThrow();

        List<CourseStop> after = revise.revise(
                USER,
                trip.id(),
                new CourseRevision(
                        List.of(draft(DAY2, "15:00", "경포대")),
                        List.of(new CourseRevision.Change(cafe.id(), draft(DAY1, "11:00", "안목 카페"))),
                        List.of(tofu.id())));

        assertThat(after).extracting(CourseStop::title).containsExactly("안목 카페", "경포대");
        assertThat(after.getFirst().time()).isEqualTo(LocalTime.of(11, 0));
        assertThat(after.getFirst().memo()).isEqualTo("창가");
        assertThat(after.getFirst().id()).as("바꾼 곳은 같은 줄이다").isEqualTo(cafe.id());
    }

    /** 기간 밖의 날로 더하고 옮겨도 받는다 — 앱이 "기간 밖 코스"로 보여 준다. */
    @Test
    void acceptsDaysOutsideTheTrip() {
        CourseStop cafe =
                add.add(USER, trip.id(), List.of(draft(DAY1, null, "카페"))).getFirst();

        List<CourseStop> after = revise.revise(
                USER,
                trip.id(),
                new CourseRevision(
                        List.of(draft(LocalDate.of(2026, 10, 9), null, "속초")),
                        List.of(new CourseRevision.Change(cafe.id(), draft(LocalDate.of(2026, 9, 30), null, "카페"))),
                        List.of()));

        assertThat(after)
                .extracting(CourseStop::day)
                .containsExactly(LocalDate.of(2026, 9, 30), LocalDate.of(2026, 10, 9));
    }

    /** 빼는 만큼 자리가 난다 — 꽉 찬 여정에서도 "하나 빼고 하나 더하기"는 된다. 늘어나서 넘으면 아무것도 쓰지 않는다. */
    @Test
    void checksTheLimitAfterRemovalsAndWritesNothingWhenOver() {
        List<CourseStop> full = add.add(
                USER, trip.id(), List.of(draft(DAY1, null, "하나"), draft(DAY1, null, "둘"), draft(DAY1, null, "셋")));

        revise.revise(
                USER,
                trip.id(),
                new CourseRevision(
                        List.of(draft(DAY2, null, "넷")),
                        List.of(),
                        List.of(full.getFirst().id())));
        assertThat(stops.of(trip.id())).extracting(CourseStop::title).containsExactly("둘", "셋", "넷");

        CourseStop two = stops.of(trip.id()).get(0);
        CourseStop three = stops.of(trip.id()).get(1);
        assertThatThrownBy(() -> revise.revise(
                        USER,
                        trip.id(),
                        new CourseRevision(
                                List.of(draft(DAY2, null, "다섯"), draft(DAY2, null, "여섯")),
                                List.of(new CourseRevision.Change(two.id(), draft(DAY2, "09:00", "둘"))),
                                List.of(three.id()))))
                .isInstanceOf(TooManyCourseStopsException.class);
        assertThat(stops.of(trip.id()))
                .as("한 줄이라도 어긋나면 아무것도 쓰지 않는다")
                .extracting(CourseStop::title)
                .containsExactly("둘", "셋", "넷");
    }

    /** 없는 줄을 가리키거나 너무 긴 이름이 섞이면 다른 줄도 쓰지 않는다. */
    @Test
    void writesNothingWhenOneLineIsWrong() {
        CourseStop cafe =
                add.add(USER, trip.id(), List.of(draft(DAY1, "10:00", "카페"))).getFirst();

        assertThatThrownBy(() -> revise.revise(
                        USER,
                        trip.id(),
                        new CourseRevision(List.of(draft(DAY2, null, "경포대")), List.of(), List.of(UUID.randomUUID()))))
                .isInstanceOf(CourseStopNotFoundException.class);
        assertThatThrownBy(() -> revise.revise(
                        USER,
                        trip.id(),
                        new CourseRevision(List.of(draft(DAY2, null, "아주아주아주아주긴이름")), List.of(), List.of(cafe.id()))))
                .isInstanceOf(InvalidCourseStopException.class);

        assertThat(stops.of(trip.id())).extracting(CourseStop::title).containsExactly("카페");
    }

    @Test
    void refusesAScheduleThatIsNotAnItinerary() {
        Schedule plain = schedules.save(Schedule.create(USER, trip(UUID.randomUUID())));

        assertThatThrownBy(() -> revise.revise(
                        USER, plain.id(), new CourseRevision(List.of(draft(DAY1, null, "카페")), List.of(), List.of())))
                .isInstanceOf(NotItineraryScheduleException.class);
    }

    /** 사람이 저장한 고치기는 메모도 보낸 값으로 바꾼다 — 화면에서 메모를 고쳤다. */
    @Test
    void aPersonsRevisionChangesTheMemoToo() {
        CourseStop cafe = add.add(
                        USER, trip.id(), List.of(new CourseStopDraft(DAY1, time("10:00"), "안목 카페", null, "창가")))
                .getFirst();

        List<CourseStop> after = revise.reviseByPerson(
                USER,
                trip.id(),
                new CourseRevision(
                        List.of(new CourseStopDraft(DAY2, null, "경포대", null, "일몰")),
                        List.of(new CourseRevision.Change(
                                cafe.id(), new CourseStopDraft(DAY1, time("11:00"), "안목 카페", null, "테라스"))),
                        List.of()));

        assertThat(after).extracting(CourseStop::memo).containsExactly("테라스", "일몰");
        assertThat(after.getFirst().id()).isEqualTo(cafe.id());
    }

    /**
     * 사람이 저장한 고치기는 앱의 코스 입력과 같은 규칙이다 — 기간 밖의 날로 더하거나 옮기지 못하고, 같은 줄을 두 번 바꾸지 못한다. 하나라도 걸리면
     * 아무것도 쓰지 않는다. 날을 그대로 둔 줄은 기간 밖에 남아 있어도 고친다.
     */
    @Test
    void aPersonsRevisionKeepsTheAppsRules() {
        CourseStop cafe =
                add.add(USER, trip.id(), List.of(draft(DAY1, null, "카페"))).getFirst();
        CourseStop outside = revise
                .revise(
                        USER,
                        trip.id(),
                        new CourseRevision(List.of(draft(LocalDate.of(2026, 10, 9), null, "속초")), List.of(), List.of()))
                .stream()
                .filter(stop -> stop.title().equals("속초"))
                .findFirst()
                .orElseThrow();

        assertThatThrownBy(() -> revise.reviseByPerson(
                        USER,
                        trip.id(),
                        new CourseRevision(
                                List.of(draft(LocalDate.of(2026, 10, 9), null, "양양")), List.of(), List.of(cafe.id()))))
                .isInstanceOf(CourseStopOutOfRangeException.class);
        assertThatThrownBy(() -> revise.reviseByPerson(
                        USER,
                        trip.id(),
                        new CourseRevision(
                                List.of(),
                                List.of(new CourseRevision.Change(
                                        cafe.id(), draft(LocalDate.of(2026, 9, 30), null, "카페"))),
                                List.of())))
                .isInstanceOf(CourseStopOutOfRangeException.class);
        assertThatThrownBy(() -> revise.reviseByPerson(
                        USER,
                        trip.id(),
                        new CourseRevision(
                                List.of(),
                                List.of(
                                        new CourseRevision.Change(cafe.id(), draft(DAY1, "10:00", "카페")),
                                        new CourseRevision.Change(cafe.id(), draft(DAY2, "11:00", "카페"))),
                                List.of())))
                .isInstanceOf(InvalidCourseStopException.class);
        assertThat(stops.of(trip.id())).extracting(CourseStop::title).containsExactly("카페", "속초");

        List<CourseStop> after = revise.reviseByPerson(
                USER,
                trip.id(),
                new CourseRevision(
                        List.of(),
                        List.of(new CourseRevision.Change(
                                outside.id(), draft(LocalDate.of(2026, 10, 9), "09:00", "속초"))),
                        List.of()));

        assertThat(after.getLast().time()).isEqualTo(LocalTime.of(9, 0));
    }

    private static NewSchedule trip(UUID categoryId) {
        return new NewSchedule(
                "강릉 여행",
                null,
                OffsetDateTime.parse("2026-10-03T00:00:00+09:00"),
                OffsetDateTime.parse("2026-10-06T00:00:00+09:00"),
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
        return new CourseStopDraft(day, time(time), title, null, null);
    }

    private static LocalTime time(String value) {
        return value == null ? null : LocalTime.parse(value);
    }
}
